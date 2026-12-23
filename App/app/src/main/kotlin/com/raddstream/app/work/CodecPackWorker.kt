package com.raddstream.app.work

import android.content.Context
import androidx.work.BackoffPolicy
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
        val sizeBytes = inputData.getLong(KEY_SIZE_BYTES, 0L)
        val signature = inputData.getString(KEY_SIG).orEmpty()
        if (!url.startsWith("https://") || version <= 0 ||
            !sha.matches(Regex("^[0-9a-f]{64}$"))
        ) {
            return Result.success() // unverifiable: never download
        }
        val dir = File(applicationContext.filesDir, "codec-pack")
            .apply { mkdirs() }
        val part = File(dir, "pack-v$version.bin.part")
        val dest = File(dir, "pack-v$version.bin")
        val total0 = if (sizeBytes > 0) sizeBytes
            else sizeMb.toLong() * 1024 * 1024
        if (dest.exists() && verifyFile(dest, sha, total0, signature)) {
            return Result.success()
        }
        val total = if (sizeBytes > 0) sizeBytes
            else sizeMb.toLong() * 1024 * 1024
        File(dir, "last-attempt.txt")
            .writeText(System.currentTimeMillis().toString())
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
                    val buf = ByteArray(64 * 1024)
                    var written = if (append) offset else 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        written += n
                        // Cap: a wrong/hostile body cannot fill disk.
                        if (total > 0 && written > total) {
                            part.delete(); return Result.retry()
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!verifyFile(part, sha, total, signature)) {
            part.delete() // corrupt: repair by fresh download next check
            return Result.retry()
        }
        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) return Result.retry()
        File(dir, "installed-version.txt").writeText(version.toString())
        File(dir, "installed-sha.txt").writeText(sha.lowercase())
        Result.success()
    }.getOrDefault(Result.retry())

    private fun verifyFile(
        file: File, sha: String, expectedBytes: Long, signature: String,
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
            sha, actual, expectedBytes,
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
        private const val KEY_SIZE_BYTES = "size_bytes"
        private const val KEY_SIG = "sig"
        /**
         * Ed25519 pack signing key (X.509 DER, base64), pinned
         * 23 Dec 2026 with codec pack v1. Private key stays on the
         * Frankfurt VM outside git (~/private/codec-pack, 600).
         * Signature = Ed25519 over the pack SHA-256 hex text.
         */
        const val PINNED_PUBLIC_KEY_B64 =
            "MCowBQYDK2VwAyEA3MAtfBf+NcsLqduvYs+uQXCXHymYYzRv9m2UWN8objE="

        /** Remember panel codec config for the player error path. */
        fun rememberConfig(context: Context, tokens: AppDesignTokens) {
            runCatching {
                val dir = File(context.filesDir, "codec-pack")
                    .apply { mkdirs() }
                File(dir, "panel-config.txt").writeText(tokens.encode())
            }
        }

        /**
         * Before/after an unsupported-format failure: light check,
         * enqueue setup if missing/old/corrupt, return waiting text.
         * Present+ok or bundled -> null (no request, no message).
         */
        fun checkBeforeUnsupported(
            context: Context, bundledAvailable: Boolean,
        ): String? {
            if (bundledAvailable) return null
            val tokens = runCatching {
                AppDesignTokens.decode(
                    File(context.filesDir, "codec-pack/panel-config.txt")
                        .readText())
            }.getOrDefault(AppDesignTokens())
            val action = CodecPack.check(
                tokens, localState(context, tokens),
                System.currentTimeMillis())
            if (action == CodecPack.Action.REQUEST_DOWNLOAD ||
                action == CodecPack.Action.UPDATE ||
                action == CodecPack.Action.REPAIR
            ) enqueue(context, tokens)
            return if (tokens.codecPackEnabled) {
                tokens.codecWaitingText.ifBlank { CodecPack.WAITING_TEXT }
            } else null
        }

        fun enqueue(context: Context, tokens: AppDesignTokens): Boolean {
            rememberConfig(context, tokens)
            if (!tokens.codecPackEnabled ||
                tokens.codecPackUrl.isBlank() ||
                tokens.codecPackVersion <= 0 ||
                !tokens.codecPackSha256
                    .matches(Regex("^[0-9a-f]{64}$"))
            ) return false
            val request = OneTimeWorkRequestBuilder<CodecPackWorker>()
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL, 1,
                    java.util.concurrent.TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(
                            if (tokens.codecPackWifiOnly) {
                                NetworkType.UNMETERED
                            } else NetworkType.CONNECTED)
                        .build(),
                )
                .setInputData(
                    workDataOf(
                        KEY_URL to tokens.codecPackUrl,
                        KEY_VERSION to tokens.codecPackVersion,
                        KEY_SHA to tokens.codecPackSha256,
                        KEY_SIZE_MB to tokens.codecPackSizeMb,
                        KEY_SIZE_BYTES to tokens.codecPackSizeBytes,
                        KEY_SIG to tokens.codecPackSignature,
                    ),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_NAME, ExistingWorkPolicy.KEEP, request,
            )
            return true
        }

        /**
         * Light start check: version file + exact size + stored sha
         * (written only after full hash+signature verify at install).
         * Same-size bit-rot is caught by worker verify / Repair.
         */
        fun localState(
            context: Context,
            tokens: AppDesignTokens? = null,
        ): CodecPack.LocalState {
            val dir = File(context.filesDir, "codec-pack")
            val version = runCatching {
                File(dir, "installed-version.txt").readText()
                    .trim().toInt()
            }.getOrDefault(0)
            val file = File(dir, "pack-v$version.bin")
            val storedSha = runCatching {
                File(dir, "installed-sha.txt").readText().trim()
            }.getOrDefault("")
            val expectedSha = tokens?.codecPackSha256.orEmpty()
            val lastAttempt = runCatching {
                File(dir, "last-attempt.txt").readText().trim().toLong()
            }.getOrDefault(0L)
            return CodecPack.LocalState(
                installedVersion = if (file.exists()) version else 0,
                sizeBytes = if (file.exists()) file.length() else 0,
                sha256Ok = file.exists() && storedSha.isNotBlank() &&
                    (expectedSha.isBlank() ||
                        storedSha.equals(expectedSha, ignoreCase = true)),
                signatureOk = file.exists() && storedSha.isNotBlank(),
                lastAttemptMs = lastAttempt,
            )
        }

        fun deletePack(context: Context) {
            File(context.filesDir, "codec-pack").deleteRecursively()
        }
    }
}
