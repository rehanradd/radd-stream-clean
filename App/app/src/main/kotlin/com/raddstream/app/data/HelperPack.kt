package com.raddstream.app.data

import com.raddstream.app.network.models.VipHelperConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Optional signed helper pack (Lane 2, 23 Dec 2026).
 *
 * Safest feasible pack = signed SCRIPT bundle only, never native
 * code, so the base app stays light (no Python/JS engine bytes).
 * Download happens only when admin master ON + user Helper ON
 * (test mode: owner device first), on Wi-Fi and mobile data, with
 * no battery/Wi-Fi gates. Panel pins {version,url,sha256,size};
 * size + SHA-256 are verified before install, native/dex/apk
 * entries, traversal, oversize and non-whitelist scripts are
 * refused, and the pack can be deleted or rolled back. Kill
 * switch / master OFF = no download, no run, pack deleted by
 * caller via [HelperPackStore.deleteAll].
 *
 * Full-engine verdict (docs/helper-pack-design.md): AndroidX
 * JavaScriptEngine system sandbox is the best future full-JS path
 * (~20 KB lib, isolated process, heap cap, close = terminate);
 * QuickJS native needs a wrapper exposing interrupt+memory limits;
 * downloaded CPython (+15-30 MB, full app permissions) is refused.
 * Python/JS pack scripts run through [WhitelistScriptRunner].
 */
data class HelperPackManifest(
    val version: Int = 0,
    val url: String = "",
    val sha256: String = "",
    val sizeBytes: Int = 0,
    val kind: String = "script-bundle",
    val mode: String = "test", // test | published
    val schedule: String = "weekly", // manual|weekly|monthly|rare
    val minAppVersion: Int = 0,
    val masterEnabled: Boolean = false,
    val killSwitch: Boolean = false,
    /** Panel HMAC hex (format-checked only; see signing note). */
    val signature: String = "",
)

object HelperPack {
    const val MAX_PACK_BYTES = 256 * 1024
    const val MAX_ENTRIES = 8
    private val refusedSuffix = listOf(
        ".so", ".dex", ".apk", ".aab", ".jar", ".exe", ".sh",
        ".bin", ".wasm", ".dll", ".dylib",
    )
    private val entryRe = Regex("""^[a-z0-9][a-z0-9_-]*\.(py|js)$""")
    private val shaRe = Regex("""^[0-9a-f]{64}$""")

    /** Parse panel config pack block. Master OFF/kill/no pack = null
     *  = zero device access, nothing downloads. */
    fun fromConfig(helper: Map<String, Any?>?): HelperPackManifest? {
        if (helper == null) return null
        val master = helper["master_enabled"] == true ||
            helper["enabled"] == true
        if (!master || helper["kill_switch"] == true) return null
        val pack = helper["pack"] as? Map<*, *> ?: return null
        fun str(k: String) = pack[k]?.toString() ?: ""
        fun num(k: String) = (pack[k] as? Number)?.toLong() ?: 0L
        val m = HelperPackManifest(
            version = num("version").toInt(), url = str("url"),
            sha256 = str("sha256").lowercase(),
            sizeBytes = num("size_bytes").toInt(),
            kind = str("kind").ifEmpty { "script-bundle" },
            mode = str("mode").ifEmpty { "test" },
            schedule = str("schedule").ifEmpty { "weekly" },
            minAppVersion = num("min_app_version").toInt(),
            masterEnabled = true, killSwitch = false,
            signature = str("signature").lowercase(),
        )
        return m.takeIf { validate(it) == null }
    }

    /** Null = pinned correctly. Native/engine packs refused. */
    fun validate(m: HelperPackManifest): String? = when {
        m.kind != "script-bundle" -> "kind_refused"
        m.version <= 0 -> "version_refused"
        !m.url.startsWith("https://") -> "url_refused"
        !shaRe.matches(m.sha256) -> "sha_refused"
        m.sizeBytes !in 1..MAX_PACK_BYTES -> "size_refused"
        m.mode !in setOf("test", "published") -> "mode_refused"
        m.signature.isNotEmpty() && !shaRe.matches(m.signature) ->
            "signature_refused"
        else -> null
    }

    /** Null = may download/run. Simple on/off only: no battery,
     *  Wi-Fi, charging or playback checks. */
    fun refuseReason(
        m: HelperPackManifest, userOn: Boolean,
        isOwnerTestDevice: Boolean, lastRunMs: Long, nowMs: Long,
        appVersion: Int = Int.MAX_VALUE,
    ): String? = when {
        !m.masterEnabled -> "master_off"
        m.killSwitch -> "kill_switch"
        validate(m) != null -> validate(m)
        appVersion < m.minAppVersion -> "app_too_old"
        m.mode == "test" && !isOwnerTestDevice -> "test_owner_only"
        !userOn -> "user_off" // download/run only after user ON, test too
        !scriptScheduleDue(m.schedule, lastRunMs, nowMs) ->
            "not_scheduled"
        else -> null
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * Verify pinned size+SHA, then unzip in memory refusing native
     * entries, traversal, oversize and harmful scripts. Returns
     * entry -> source, or null on any refusal.
     */
    fun verifyAndExtract(
        data: ByteArray, m: HelperPackManifest,
    ): Map<String, String>? {
        if (data.isEmpty() || data.size > MAX_PACK_BYTES) return null
        if (data.size != m.sizeBytes) return null
        if (sha256Hex(data) != m.sha256) return null
        val out = mutableMapOf<String, String>()
        var manifest: String? = null
        var entries = 0
        val seen = mutableSetOf<String>()
        try {
            ZipInputStream(ByteArrayInputStream(data)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) return null
                    val name = e.name
                    if (!seen.add(name)) return null // duplicate entry
                    if (name.startsWith("/") || name.contains("..") ||
                        name.contains("\\") ||
                        refusedSuffix.any { name.lowercase().endsWith(it) }
                    ) return null
                    // Capped streaming read: a 256KB zip must not expand
                    // to gigabytes in memory (zip bomb refused early).
                    val cap = ScriptSafety.MAX_SCRIPT_BYTES
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (true) {
                        val n = zip.read(chunk)
                        if (n < 0) break
                        if (buf.size() + n > cap) return null
                        buf.write(chunk, 0, n)
                    }
                    val text = Charsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(buf.toByteArray()))
                        .toString()
                    if (name == "manifest.json") {
                        manifest = text
                        continue
                    }
                    if (!entryRe.matches(name)) return null
                    if (WhitelistScriptRunner.refuseReason(text) != null) {
                        return null // harmful refused in app too
                    }
                    out[name] = text
                }
            }
        } catch (e: Exception) {
            return null
        }
        // Manifest must bind exactly these scripts at this version:
        // kind, version and per-entry SHA-256 all checked, so a pack
        // cannot smuggle an unlisted or swapped script past the pin.
        val man = manifest ?: return null
        if (out.isEmpty()) return null
        return try {
            val obj = com.google.gson.JsonParser.parseString(man)
                .asJsonObject
            if (obj.get("kind")?.asString != "script-bundle") return null
            if (obj.get("version")?.asInt != m.version) return null
            val listed = obj.getAsJsonObject("entries") ?: return null
            if (listed.keySet() != out.keys) return null
            for ((name, source) in out) {
                if (listed.get(name)?.asString != sha256Hex(
                        source.toByteArray(Charsets.UTF_8),
                    )
                ) return null
            }
            out
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Download (https only, size-capped stream, timeouts) and
     * verify. Caller must check [refuseReason] first; this also
     * re-checks the pin. Null = refused/failed, nothing installed.
     */
    fun download(m: HelperPackManifest): ByteArray? {
        if (validate(m) != null) return null
        var conn: HttpURLConnection? = null
        val startedMs = System.currentTimeMillis()
        return try {
            conn = URL(m.url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.instanceFollowRedirects = false // https pin, no hop
            val code = conn.responseCode
            com.raddstream.app.diagnostics.DiagnosticsBus.recordRawHttp(
                door = "helper-pack", method = "GET", status = code,
                durationMs = System.currentTimeMillis() - startedMs,
                responseHeaderNames = conn.headerFields.keys.filterNotNull(),
            )
            if (code != 200) return null
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_PACK_BYTES) return null
                }
            }
            out.toByteArray().takeIf {
                verifyAndExtract(it, m) != null
            }
        } catch (e: Exception) {
            com.raddstream.app.diagnostics.DiagnosticsBus.recordRawHttp(
                door = "helper-pack", method = "GET", status = null,
                durationMs = System.currentTimeMillis() - startedMs,
                failureClass = e::class.java.simpleName,
            )
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Run one pack script through the whitelist runner gates. */
    fun runScript(
        m: HelperPackManifest, entry: String, source: String,
        userOn: Boolean, isOwnerTestDevice: Boolean,
        lastRunMs: Long, nowMs: Long, host: HelperHostApi,
    ): ScriptRunOutcome {
        if (!entryRe.matches(entry)) {
            return ScriptRunOutcome(false, "harmful")
        }
        refuseReason(m, userOn, isOwnerTestDevice, lastRunMs, nowMs)
            ?.let { return ScriptRunOutcome(false, it) }
        val pkg = ScriptPackage(
            name = entry,
            lang = if (entry.endsWith(".js")) ScriptLang.JS
            else ScriptLang.PYTHON,
            version = m.version, source = source,
            sha256 = WhitelistScriptRunner.sha256Hex(source),
            mode = m.mode, masterEnabled = true, killSwitch = false,
            schedule = m.schedule,
        )
        return WhitelistScriptRunner.run(
            pkg, userOn, isOwnerTestDevice, lastRunMs, nowMs, host,
        )
    }
}

/**
 * On-disk pack store: current + previous (rollback), atomic install
 * (tmp file then rename), read-only files, delete anytime. Only
 * verified script text is stored, never executable code.
 */
class HelperPackStore(private val dir: File) {
    private fun slot(name: String) = File(dir, name)
    private fun versionFile(name: String) = File(dir, "$name.version")

    fun installedVersion(): Int =
        versionFile("current").takeIf { it.isFile }
            ?.readText()?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    fun previousVersion(): Int =
        versionFile("previous").takeIf { it.isFile }
            ?.readText()?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    fun install(m: HelperPackManifest, data: ByteArray): Boolean {
        val scripts = HelperPack.verifyAndExtract(data, m) ?: return false
        if (!dir.exists()) dir.mkdirs()
        // Keep current as previous for rollback.
        slot("current").takeIf { it.isFile }?.let {
            it.setWritable(true)
            it.copyTo(slot("previous"), overwrite = true)
            versionFile("current").takeIf { f -> f.isFile }?.copyTo(
                versionFile("previous"), overwrite = true,
            )
        }
        val tmp = File(dir, "current.tmp")
        tmp.setWritable(true)
        // Store as name\0source\0 pairs; scripts already validated.
        tmp.writeText(
            scripts.entries.sortedBy { it.key }
                .joinToString("\u0000") { "${it.key}\u0001${it.value}" },
        )
        val cur = slot("current")
        cur.setWritable(true)
        if (!tmp.renameTo(cur)) {
            tmp.copyTo(cur, overwrite = true); tmp.delete()
        }
        cur.setReadOnly()
        versionFile("current").writeText(m.version.toString())
        return true
    }

    fun scripts(): Map<String, String> {
        val f = slot("current")
        if (!f.isFile) return emptyMap()
        return f.readText().split("\u0000").filter { it.isNotEmpty() }
            .mapNotNull {
                val i = it.indexOf('\u0001')
                if (i <= 0) null else it.substring(0, i) to
                    it.substring(i + 1)
            }.filter { (name, source) ->
                // Stored text is re-validated on load: a tampered
                // store file never reaches the runner.
                Regex("^[a-z0-9][a-z0-9_-]*\\.(py|js)$").matches(name) &&
                    WhitelistScriptRunner.refuseReason(source) == null
            }.toMap()
    }

    /** Roll back to previous pack. False = none kept. */
    fun rollback(): Boolean {
        val prev = slot("previous")
        if (!prev.isFile) return false
        val cur = slot("current")
        cur.setWritable(true); prev.setWritable(true)
        val tmp = File(dir, "rollback.tmp")
        cur.takeIf { it.isFile }?.copyTo(tmp, overwrite = true)
        prev.copyTo(cur, overwrite = true)
        if (tmp.isFile) tmp.copyTo(prev, overwrite = true)
        val pv = versionFile("previous").takeIf { it.isFile }
            ?.readText()
        val cv = versionFile("current").takeIf { it.isFile }
            ?.readText()
        if (pv != null) versionFile("current").writeText(pv)
        if (cv != null) versionFile("previous").writeText(cv)
        cur.setReadOnly()
        return true
    }

    /** User OFF / kill switch / delete pack: remove everything. */
    fun deleteAll() {
        dir.listFiles()?.forEach { it.setWritable(true); it.delete() }
    }
}

/**
 * Config -> manifest. Master OFF / kill / no pack = null = zero
 * device access, nothing downloads (default OFF).
 */
fun HelperPack.manifestFrom(helper: VipHelperConfig?): HelperPackManifest? {
    if (helper == null) return null
    val master = helper.masterEnabled == true || helper.enabled == true
    if (!master || helper.killSwitch == true) return null
    val pack = helper.pack ?: return null
    val m = HelperPackManifest(
        version = pack.version ?: 0,
        url = pack.url ?: "",
        sha256 = (pack.sha256 ?: "").lowercase(),
        sizeBytes = pack.sizeBytes ?: 0,
        kind = pack.kind?.ifEmpty { "script-bundle" } ?: "script-bundle",
        mode = pack.mode?.ifEmpty { "test" } ?: "test",
        schedule = pack.schedule?.ifEmpty { "weekly" } ?: "weekly",
        minAppVersion = pack.minAppVersion ?: 0,
        masterEnabled = true, killSwitch = false,
        signature = (pack.signature ?: "").lowercase(),
    )
    return m.takeIf { validate(it) == null }
}

/**
 * One sync decision, called on every config poll and on the
 * Settings toggle. Simple on/off only: no battery/Wi-Fi gates.
 * OFF (admin master, kill, no pack, or user OFF for a published
 * pack) deletes any installed pack. ON downloads only a newer
 * pinned version, verifies size+SHA+whitelist, installs atomically.
 * Test pack: owner test device only, checked before any download.
 * Returns a short status word for Settings/logs; never throws.
 */
object HelperPackSync {
    fun sync(
        store: HelperPackStore,
        manifest: HelperPackManifest?,
        userOn: Boolean,
        isOwnerTestDevice: Boolean,
        appVersion: Int = Int.MAX_VALUE,
        download: (HelperPackManifest) -> ByteArray? =
            { HelperPack.download(it) },
    ): String {
        if (manifest == null) {
            val had = store.installedVersion() > 0
            store.deleteAll()
            return if (had) "off_deleted" else "off"
        }
        if (!userOn) { // user OFF deletes, test pack included
            val had = store.installedVersion() > 0
            store.deleteAll()
            return if (had) "user_off_deleted" else "user_off"
        }
        // Schedule gates running, not installing a newer pin.
        HelperPack.refuseReason(
            manifest, userOn, isOwnerTestDevice,
            lastRunMs = 0, nowMs = System.currentTimeMillis(),
            appVersion = appVersion,
        )?.let { return it }
        if (store.installedVersion() == manifest.version &&
            store.scripts().isNotEmpty()
        ) return "ready"
        val data = runCatching { download(manifest) }.getOrNull()
        if (data == null || !store.install(manifest, data)) {
            // Panel rollback to the kept previous pack works even if
            // the old URL is gone: local rollback, no download needed.
            if (manifest.version < store.installedVersion() &&
                manifest.version == store.previousVersion() &&
                store.rollback()
            ) return "rolled_back"
            return if (data == null) "download_refused"
            else "install_refused"
        }
        return "installed"
    }
}
