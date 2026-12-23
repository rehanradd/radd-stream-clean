package com.raddstream.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.raddstream.app.data.AppDesignTokens
import com.raddstream.app.data.CodecPack
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64

/**
 * Codec pack setup: first install / missing / old / corrupt ->
 * background download when internet is available, app stays usable,
 * resume via Range, verify size + SHA-256 + signature (when given)
 * before install. Failure is quiet; checker retries after a gap.
 * Native loading of the pack is the remaining step (see
 * docs/codec-pack-size.md) — this worker never executes pack code.
 */
class CodecPackWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        val url = inputData.getString(KEY_URL).orEmpty()
        val version = inputData.getInt(KEY_VERSION, 0)
        val sha = inputData.getString(KEY_SHA).orEmpty()
        val sizeMb = inputData.getInt(KEY_SIZE_MB, 0)
        val signature = inputData.getString(KEY_SIG).orEmpty()
        if (!url.startsWith("https://") || version <= 0) {
            return Result.success()
        }
        val dir = File(applicationContext.filesDir, "codec-pack")
            .apply { mkdirs() }
        val part = File(dir, "pack-v$version.bin.part")
        val dest = File(dir, "pack-v$version.bin")
        if (dest.exists() && verifyFile(dest, sha, sizeMb, signature)) {
            return Result.success()
        }
        val total = sizeMb.toLong() * 1024 * 1024
        val offset = CodecPack.resumeOffset(
            if (part.exists()) part.length() else 0L, total,
        )
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) return Result.retry()
            val append = offset > 0 && code == 206
            conn.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { out ->
                    input.copyTo(out, 64 * 1024)
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!verifyFile(part, sha, sizeMb, signature)) {
            part.delete() // corrupt: repair by fresh download next check
            return Result.retry()
        }
        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) return Result.retry()
        File(dir, "installed-version.txt").writeText(version.toString())
        Result.success()
    }.getOrDefault(Result.retry())

    private fun verifyFile(
        file: File, sha: String, sizeMb: Int, signature: String,
    ): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        // Signature format: base64 Ed25519 over the SHA-256 hex text,
        // verified against the pinned key when both are supplied.
        // No key pinned yet = signature check stays a design gate:
        // a supplied signature without a verifier fails closed.
        val sigOk = signature.isBlank() ||
            verifyEd25519(signature, actual)
        return CodecPack.verify(
            sha, actual,
            if (sizeMb > 0) sizeMb.toLong() * 1024 * 1024 else 0L,
            file.length(), signature.isNotBlank(), sigOk,
        )
    }

    private fun verifyEd25519(signatureB64: String, message: String): Boolean =
        runCatching {
            val keyB64 = PINNED_PUBLIC_KEY_B64
            if (keyB64.isBlank()) return false
            val key = java.security.KeyFactory.getInstance("Ed25519")
                .generatePublic(
                    java.security.spec.X509EncodedKeySpec(
                        Base64.getDecoder().decode(keyB64),
                    ),
                )
            java.security.Signature.getInstance("Ed25519").run {
                initVerify(key)
                update(message.toByteArray(Charsets.UTF_8))
                verify(Base64.getDecoder().decode(signatureB64))
            }
        }.getOrDefault(false)

    companion object {
        const val UNIQUE_NAME = "codec-pack-setup"
        private const val KEY_URL = "url"
        private const val KEY_VERSION = "version"
        private const val KEY_SHA = "sha"
        private const val KEY_SIZE_MB = "size_mb"
        private const val KEY_SIG = "sig"
        /** Pin the pack signing key here before publishing a pack. */
        const val PINNED_PUBLIC_KEY_B64 = ""

        fun enqueue(context: Context, tokens: AppDesignTokens) {
            if (!tokens.codecPackEnabled ||
                tokens.codecPackUrl.isBlank() ||
                tokens.codecPackVersion <= 0
            ) return
            val request = OneTimeWorkRequestBuilder<CodecPackWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setInputData(
                    workDataOf(
                        KEY_URL to tokens.codecPackUrl,
                        KEY_VERSION to tokens.codecPackVersion,
                        KEY_SHA to tokens.codecPackSha256,
                        KEY_SIZE_MB to tokens.codecPackSizeMb,
                        KEY_SIG to tokens.codecPackSignature,
                    ),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_NAME, ExistingWorkPolicy.KEEP, request,
            )
        }

        fun localState(context: Context): CodecPack.LocalState {
            val dir = File(context.filesDir, "codec-pack")
            val version = runCatching {
                File(dir, "installed-version.txt").readText()
                    .trim().toInt()
            }.getOrDefault(0)
            val file = File(dir, "pack-v$version.bin")
            return CodecPack.LocalState(
                installedVersion = if (file.exists()) version else 0,
                sizeBytes = if (file.exists()) file.length() else 0,
                sha256Ok = file.exists(),
                signatureOk = file.exists(),
            )
        }

        fun deletePack(context: Context) {
            File(context.filesDir, "codec-pack").deleteRecursively()
        }
    }
}
