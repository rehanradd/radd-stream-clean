package com.raddstream.app.work

import android.content.Context
import android.os.Build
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
import com.raddstream.app.data.CodecPackInstaller
import com.raddstream.app.data.Ed25519Verify
import com.raddstream.app.diagnostics.DiagnosticsBus
import com.raddstream.app.player.FfmpegSupport
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Codec pack setup (Lane1 23 Dec 2026): first install / missing /
 * old / corrupt -> background download of this phone ABI pack when
 * internet is available, app stays usable, resume via Range, verify
 * exact size + SHA-256 + Ed25519 signature, safe-unzip the 7 FFmpeg
 * .so files into the private codec-pack dir, then System.load them
 * in dependency order. Failure is quiet; checker retries after a
 * gap. Panel OFF (default) = this never runs and the bundled
 * decoder ships as before.
 */
class CodecPackWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        DiagnosticsBus.recordBackground("CodecPackWorker", "start")
        val result = runCatching { doWorkInner() }
        result.onSuccess {
            DiagnosticsBus.recordBackground(
                "CodecPackWorker", "ok", detail = "result=$it",
            )
        }.onFailure {
            DiagnosticsBus.recordBackground("CodecPackWorker", "error", error = it)
        }
        return result.getOrDefault(Result.retry())
    }

    private suspend fun doWorkInner(): Result = runCatching {
        val url = inputData.getString(KEY_URL).orEmpty()
        val version = inputData.getInt(KEY_VERSION, 0)
        val sha = inputData.getString(KEY_SHA).orEmpty()
        val sizeBytes = inputData.getLong(KEY_SIZE_BYTES, 0L)
        val signature = inputData.getString(KEY_SIG).orEmpty()
        val abi = inputData.getString(KEY_ABI).orEmpty()
        if (!url.startsWith("https://") || version <= 0 ||
            abi !in CodecPack.KNOWN_ABIS ||
            abi !in Build.SUPPORTED_ABIS.toList() ||
            !sha.matches(Regex("^[0-9a-f]{64}$"))
        ) {
            return Result.success() // unverifiable/wrong ABI: never download
        }
        val dir = packDir(applicationContext)
        if (installedWhole(dir, version, abi, sha)) {
            ensureLoaded(applicationContext)
            return Result.success()
        }
        File(dir, "last-attempt.txt")
            .writeText(System.currentTimeMillis().toString())
        val part = File(dir, "pack-v$version-$abi.zip.part")
        val zip = File(dir, "pack-v$version-$abi.zip")
        if (!zip.exists() || !verifyFile(zip, sha, sizeBytes, signature)) {
            zip.delete()
            val offset = CodecPack.resumeOffset(
                if (part.exists()) part.length() else 0L, sizeBytes,
            )
            val conn = (URL(url).openConnection() as HttpURLConnection)
                .apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    if (offset > 0) {
                        setRequestProperty("Range", "bytes=$offset-")
                    }
                }
            try {
                val startedMs = System.currentTimeMillis()
                val code = conn.responseCode
                DiagnosticsBus.recordRawHttp(
                    door = "codec-pack", method = "GET", status = code,
                    durationMs = System.currentTimeMillis() - startedMs,
                    responseHeaderNames = conn.headerFields.keys.filterNotNull(),
                    rangePresent = offset > 0,
                )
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
                            if (sizeBytes > 0 && written > sizeBytes) {
                                part.delete(); return Result.retry()
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (!verifyFile(part, sha, sizeBytes, signature)) {
                part.delete() // corrupt: repair by fresh download
                return Result.retry()
            }
            if (!part.renameTo(zip)) return Result.retry()
        }
        // Verified zip -> safe unzip to staging, atomic swap in.
        val staging = File(dir, "lib-staging")
        staging.deleteRecursively()
        val sizes = CodecPackInstaller.extract(zip, abi, staging)
        if (sizes == null) {
            staging.deleteRecursively()
            zip.delete() // verified bytes but unusable pack: refetch
            return Result.retry()
        }
        val libDir = File(dir, "lib")
        val oldDir = File(dir, "lib-old")
        oldDir.deleteRecursively()
        if (libDir.exists() && !libDir.renameTo(oldDir)) {
            staging.deleteRecursively()
            return Result.retry()
        }
        if (!staging.renameTo(libDir)) {
            if (oldDir.exists()) oldDir.renameTo(libDir)
            staging.deleteRecursively()
            return Result.retry()
        }
        oldDir.deleteRecursively()
        File(dir, "installed-version.txt").writeText(version.toString())
        File(dir, "installed-sha.txt").writeText(sha.lowercase())
        File(dir, "installed-abi.txt").writeText(abi)
        File(dir, "installed-size.txt").writeText(sizeBytes.toString())
        File(dir, "installed-manifest.txt")
            .writeText(CodecPackInstaller.manifestText(sizes))
        zip.delete() // libs installed; zip bytes no longer needed
        ensureLoaded(applicationContext)
        Result.success()
    }.getOrDefault(Result.retry())

    private fun verifyFile(
        file: File, sha: String, expectedBytes: Long, signature: String,
    ): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        val actual = CodecPackInstaller.sha256Hex(file)
        // Signature: base64 Ed25519 over the SHA-256 hex text,
        // verified against the pinned key. A supplied signature
        // that does not verify fails closed.
        val sigOk = signature.isBlank() ||
            verifyEd25519(signature, actual)
        return CodecPack.verify(
            sha, actual, expectedBytes,
            file.length(), signature.isNotBlank(), sigOk,
        )
    }

    companion object {
        const val UNIQUE_NAME = "codec-pack-setup"
        private const val KEY_URL = "url"
        private const val KEY_VERSION = "version"
        private const val KEY_SHA = "sha"
        private const val KEY_SIZE_BYTES = "size_bytes"
        private const val KEY_SIG = "sig"
        private const val KEY_ABI = "abi"
        /**
         * Ed25519 pack signing key (X.509 DER, base64), pinned
         * 23 Dec 2026 with codec pack v1. Private key stays on the
         * Frankfurt VM outside git (~/private/codec-pack, 600).
         * Signature = Ed25519 over the pack SHA-256 hex text.
         */
        const val PINNED_PUBLIC_KEY_B64 =
            "MCowBQYDK2VwAyEA3MAtfBf+NcsLqduvYs+uQXCXHymYYzRv9m2UWN8objE="

        fun packDir(context: Context): File =
            File(context.filesDir, "codec-pack").apply { mkdirs() }

        fun verifyEd25519(signatureB64: String, message: String):
            Boolean {
            val der = runCatching {
                Base64.getDecoder().decode(PINNED_PUBLIC_KEY_B64)
            }.getOrNull() ?: return false
            val sig = runCatching {
                Base64.getDecoder().decode(signatureB64)
            }.getOrNull() ?: return false
            // Platform Ed25519 first (API 33+); pure-Kotlin verify
            // for older phones (minSdk 24) so a signed pack can
            // still install there instead of retrying forever.
            val platform = runCatching {
                val key = java.security.KeyFactory
                    .getInstance("Ed25519")
                    .generatePublic(
                        java.security.spec.X509EncodedKeySpec(der),
                    )
                java.security.Signature.getInstance("Ed25519").run {
                    initVerify(key)
                    update(message.toByteArray(Charsets.UTF_8))
                    verify(sig)
                }
            }.getOrNull()
            if (platform != null) return platform
            if (der.size < 32) return false
            return Ed25519Verify.verify(
                der.copyOfRange(der.size - 32, der.size),
                message.toByteArray(Charsets.UTF_8), sig,
            )
        }

        /** Markers + whole libs for exactly this version/abi/sha. */
        fun installedWhole(
            dir: File, version: Int, abi: String, sha: String,
        ): Boolean = runCatching {
            File(dir, "installed-version.txt").readText().trim()
                .toInt() == version &&
                File(dir, "installed-abi.txt").readText().trim() == abi &&
                File(dir, "installed-sha.txt").readText().trim()
                    .equals(sha, ignoreCase = true) &&
                CodecPackInstaller.libsWhole(
                    File(dir, "lib"),
                    CodecPackInstaller.parseManifest(
                        File(dir, "installed-manifest.txt").readText(),
                    ),
                )
        }.getOrDefault(false)

        /**
         * System.load the installed pack .so files in dependency
         * order. Must run before the first NextLib FfmpegLibrary
         * probe (its isAvailable answer is cached for the process),
         * so Application.onCreate calls this first; PlaybackService
         * calls it again before building renderers. No pack
         * installed = fast no-op, bundled decoder path unchanged.
         * Returns true only when every library loaded.
         */
        @Synchronized
        fun ensureLoaded(context: Context): Boolean {
            if (FfmpegSupport.packLoaded) return true
            return runCatching {
                val dir = File(context.filesDir, "codec-pack")
                val manifest = CodecPackInstaller.parseManifest(
                    File(dir, "installed-manifest.txt").readText(),
                )
                val libDir = File(dir, "lib")
                if (!CodecPackInstaller.libsWhole(libDir, manifest)) {
                    return false
                }
                for (lib in CodecPackInstaller.LIBS) {
                    System.load(File(libDir, lib).absolutePath)
                }
                FfmpegSupport.packLoaded = true
                true
            }.getOrDefault(false)
        }

        /** Remember panel codec config for the player error path. */
        fun rememberConfig(context: Context, tokens: AppDesignTokens) {
            runCatching {
                File(packDir(context), "panel-config.txt")
                    .writeText(tokens.encode())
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
            if (bundledAvailable || ensureLoaded(context)) return null
            val tokens = runCatching {
                AppDesignTokens.decode(
                    File(context.filesDir, "codec-pack/panel-config.txt")
                        .readText())
            }.getOrDefault(AppDesignTokens())
            val action = CodecPack.check(
                tokens, localState(context, tokens),
                System.currentTimeMillis(),
                supportedAbis = Build.SUPPORTED_ABIS.toList(),
            )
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
            val pack = CodecPack.selectPack(
                tokens, Build.SUPPORTED_ABIS.toList(),
            ) ?: return false
            if (!tokens.codecPackEnabled ||
                tokens.codecPackVersion <= 0 ||
                !pack.url.startsWith("https://")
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
                        KEY_URL to pack.url,
                        KEY_VERSION to tokens.codecPackVersion,
                        KEY_SHA to pack.sha256,
                        KEY_SIZE_BYTES to pack.sizeBytes,
                        KEY_SIG to pack.signature,
                        KEY_ABI to pack.abi,
                    ),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_NAME, ExistingWorkPolicy.KEEP, request,
            )
            return true
        }

        /**
         * Light start check: install markers + every lib present at
         * its manifest size + stored sha matching this phone pack.
         * Same-size bit-rot is caught by worker verify / Repair.
         */
        fun localState(
            context: Context,
            tokens: AppDesignTokens? = null,
        ): CodecPack.LocalState {
            val dir = File(context.filesDir, "codec-pack")
            fun text(name: String) = runCatching {
                File(dir, name).readText().trim()
            }.getOrDefault("")
            val version = text("installed-version.txt").toIntOrNull() ?: 0
            val storedSha = text("installed-sha.txt")
            val abi = text("installed-abi.txt")
            val zipSize = text("installed-size.txt").toLongOrNull() ?: 0L
            val whole = version > 0 && runCatching {
                CodecPackInstaller.libsWhole(
                    File(dir, "lib"),
                    CodecPackInstaller.parseManifest(
                        text("installed-manifest.txt"),
                    ),
                )
            }.getOrDefault(false)
            val expectedSha = tokens?.let {
                CodecPack.selectPack(it, Build.SUPPORTED_ABIS.toList())
                    ?.sha256
            }.orEmpty()
            val lastAttempt = text("last-attempt.txt").toLongOrNull() ?: 0L
            return CodecPack.LocalState(
                // Marker version stays visible when libs are corrupt
                // so the checker says REPAIR, not a fresh REQUEST.
                installedVersion = version,
                sizeBytes = zipSize,
                sha256Ok = whole && storedSha.isNotBlank() &&
                    abi in Build.SUPPORTED_ABIS.toList() &&
                    (expectedSha.isBlank() ||
                        storedSha.equals(expectedSha, ignoreCase = true)),
                signatureOk = whole && storedSha.isNotBlank(),
                lastAttemptMs = lastAttempt,
            )
        }

        /**
         * Delete the pack (Settings). Libraries already loaded in
         * this process stay loaded until the app restarts; the next
         * cold start has no pack and the checker can set it up
         * again (Repair = delete + enqueue).
         */
        fun deletePack(context: Context) {
            File(context.filesDir, "codec-pack").deleteRecursively()
        }
    }
}
