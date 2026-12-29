package com.raddstream.app.data

import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lane1 codec pack: unzip safety, Ed25519, per-ABI selection. */
class CodecPackInstallTest {

    private fun tempDir(): File =
        Files.createTempDirectory("codec-pack-test").toFile()

    private fun makeZip(
        dir: File, entries: Map<String, ByteArray>,
    ): File {
        val zip = File(dir, "pack.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
        return zip
    }

    private fun goodEntries(abi: String): MutableMap<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        for (lib in CodecPackInstaller.LIBS) {
            map["$abi/$lib"] = ByteArray(1024) { 7 }
        }
        map["pack.json"] =
            """{"pack":"radd-codec","version":1,"abi":"$abi"}"""
                .toByteArray()
        return map
    }

    @Test fun extractGoodPack() {
        val dir = tempDir()
        val zip = makeZip(dir, goodEntries("arm64-v8a"))
        val staging = File(dir, "staging")
        val sizes = CodecPackInstaller.extract(zip, "arm64-v8a", staging)
        assertNotNull(sizes)
        assertEquals(CodecPackInstaller.LIBS.toSet(), sizes!!.keys)
        assertTrue(CodecPackInstaller.libsWhole(staging, sizes))
        // Manifest round-trip + corrupt detection (one lib truncated).
        val back = CodecPackInstaller.parseManifest(
            CodecPackInstaller.manifestText(sizes))
        assertEquals(sizes, back)
        File(staging, "libavcodec.so").writeBytes(ByteArray(10))
        assertFalse(CodecPackInstaller.libsWhole(staging, sizes))
        // Missing lib = not whole.
        File(staging, "libass.so").delete()
        assertFalse(CodecPackInstaller.libsWhole(staging, sizes))
    }

    @Test fun extractFlatLayout() {
        val dir = tempDir()
        val entries = CodecPackInstaller.LIBS.associateWith {
            ByteArray(64) { 1 }
        }
        val sizes = CodecPackInstaller.extract(
            makeZip(dir, entries), "x86_64", File(dir, "s"))
        assertNotNull(sizes)
    }

    @Test fun extractRefusesBadPacks() {
        val dir = tempDir()
        // Wrong ABI folder.
        assertNull(CodecPackInstaller.extract(
            makeZip(dir, goodEntries("armeabi-v7a")),
            "arm64-v8a", File(dir, "a")))
        // pack.json abi mismatch.
        val mismatch = goodEntries("arm64-v8a")
        mismatch["pack.json"] = """{"abi":"x86"}""".toByteArray()
        assertNull(CodecPackInstaller.extract(
            makeZip(dir, mismatch), "arm64-v8a", File(dir, "b")))
        // Path traversal entry.
        val traversal = goodEntries("arm64-v8a")
        traversal["../libavutil.so"] = ByteArray(8)
        assertNull(CodecPackInstaller.extract(
            makeZip(dir, traversal), "arm64-v8a", File(dir, "c")))
        // Unknown extra entry (code must never ride along).
        val extra = goodEntries("arm64-v8a")
        extra["arm64-v8a/libevil.so"] = ByteArray(8)
        assertNull(CodecPackInstaller.extract(
            makeZip(dir, extra), "arm64-v8a", File(dir, "d")))
        // Missing one library.
        val missing = goodEntries("arm64-v8a")
        missing.remove("arm64-v8a/libmedia3ext.so")
        assertNull(CodecPackInstaller.extract(
            makeZip(dir, missing), "arm64-v8a", File(dir, "e")))
        // Corrupt zip bytes.
        val corrupt = File(dir, "corrupt.zip")
            .apply { writeBytes(ByteArray(2048) { 3 }) }
        assertNull(CodecPackInstaller.extract(
            corrupt, "arm64-v8a", File(dir, "f")))
        // Empty library.
        val empty = goodEntries("arm64-v8a")
        empty["arm64-v8a/libavutil.so"] = ByteArray(0)
        assertNull(CodecPackInstaller.extract(
            makeZip(dir, empty), "arm64-v8a", File(dir, "g")))
    }

    @Test fun writeTextIfChangedSkipsIdenticalRewrite() {
        // Scope B: panel config / install markers must not be
        // rewritten byte-for-byte on every start check.
        val dir = tempDir()
        val file = File(dir, "panel-config.txt")
        assertTrue(CodecPackInstaller.writeTextIfChanged(file, "v1"))
        assertEquals("v1", file.readText())
        // Pin mtime in the past: an identical rewrite would bump it.
        assertTrue(file.setLastModified(1_000_000L))
        assertFalse(CodecPackInstaller.writeTextIfChanged(file, "v1"))
        assertEquals(1_000_000L, file.lastModified())
        // A real change still writes.
        assertTrue(CodecPackInstaller.writeTextIfChanged(file, "v2"))
        assertEquals("v2", file.readText())
    }

    @Test fun ed25519RealPackVector() {
        // Real codec pack v1 arm64-v8a: pinned key, sha256, signature
        // (packs-v1.json on the server, verified with openssl too).
        val der = Base64.getDecoder().decode(
            "MCowBQYDK2VwAyEA3MAtfBf+NcsLqduvYs+uQXCXHymYYzRv9m2UWN8objE=")
        val pub = der.copyOfRange(der.size - 32, der.size)
        val sha = "95e61e5999339302232d5735fc4b066ea189ef736f34d" +
            "814f5fd550b98d7b85a"
        val sig = Base64.getDecoder().decode(
            "ocfmcGorTMpgY9bTdyF6x89fwCwhpzSaZHN8E67CfWJfVXXD70YLjnURf" +
                "Xiu5KNl92rVjamwYYDPurnaQte3Dw==")
        assertTrue(Ed25519Verify.verify(pub, sha.toByteArray(), sig))
        // Tampered message / signature / key all fail.
        assertFalse(Ed25519Verify.verify(
            pub, "0".repeat(64).toByteArray(), sig))
        val badSig = sig.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertFalse(Ed25519Verify.verify(pub, sha.toByteArray(), badSig))
        assertFalse(Ed25519Verify.verify(
            ByteArray(32) { 1 }, sha.toByteArray(), sig))
        assertFalse(Ed25519Verify.verify(pub, sha.toByteArray(),
            ByteArray(10)))
    }

    private fun packLine(abi: String) =
        "$abi|https://x.invalid/codec-pack-v1-$abi.zip|5922895|" +
            "a".repeat(64) + "|c2ln"

    @Test fun perAbiSelection() {
        val tokens = AppDesignTokens(
            codecPackEnabled = true, codecPackVersion = 1_000_000,
            codecPackVersionName = "1",
            codecPacks = listOf("arm64-v8a", "armeabi-v7a", "x86",
                "x86_64").joinToString("\n") { packLine(it) },
        )
        assertEquals("arm64-v8a", CodecPack.selectPack(
            tokens, listOf("arm64-v8a", "armeabi-v7a"))?.abi)
        assertEquals("armeabi-v7a", CodecPack.selectPack(
            tokens, listOf("armeabi-v7a"))?.abi)
        assertEquals("x86_64", CodecPack.selectPack(
            tokens, listOf("x86_64", "x86"))?.abi)
        // Unknown ABI: no pack, never another ABI files.
        assertNull(CodecPack.selectPack(tokens, listOf("riscv64")))
        // Per-ABI packs present but none for this phone: no legacy
        // fallback even if legacy fields are set.
        assertNull(CodecPack.selectPack(
            tokens.copy(codecPackUrl = "https://x.invalid/p.zip",
                codecPackSha256 = "b".repeat(64),
                codecPackSizeBytes = 10),
            listOf("riscv64")))
        // Checker states on per-ABI tokens.
        assertEquals(CodecPack.Action.REQUEST_DOWNLOAD,
            CodecPack.check(tokens, CodecPack.LocalState(), 10_000,
                supportedAbis = listOf("arm64-v8a")))
        assertEquals(CodecPack.Action.NONE,
            CodecPack.check(tokens,
                CodecPack.LocalState(1_000_000, 5922895, true, true),
                10_000, supportedAbis = listOf("arm64-v8a")))
        assertEquals(CodecPack.Action.UPDATE,
            CodecPack.check(tokens,
                CodecPack.LocalState(1, 123, true, true),
                10_000, supportedAbis = listOf("arm64-v8a")))
        assertEquals(CodecPack.Action.REPAIR,
            CodecPack.check(tokens,
                CodecPack.LocalState(1_000_000, 123, false, true),
                10_000, supportedAbis = listOf("arm64-v8a")))
        assertEquals(CodecPack.Action.NONE,
            CodecPack.check(tokens, CodecPack.LocalState(), 10_000,
                supportedAbis = listOf("riscv64")))
        // Config safety accepts per-ABI-only enabled config.
        assertTrue(ConfigSafety.validate(tokens))
        // Tokens encode/decode keeps per-ABI packs (cold-start copy).
        val back = AppDesignTokens.decode(tokens.encode())
        assertEquals(tokens.codecPacks, back.codecPacks)
    }

    @Test fun legacySelectionGuardsWrongAbi() {
        val legacy = AppDesignTokens(
            codecPackEnabled = true, codecPackVersion = 1,
            codecPackVersionName = "1",
            codecPackUrl =
                "https://x.invalid/codec-pack-v1-arm64-v8a.zip",
            codecPackSha256 = "a".repeat(64),
            codecPackSizeBytes = 5922895,
        )
        assertEquals("arm64-v8a", CodecPack.selectPack(
            legacy, listOf("arm64-v8a"))?.abi)
        // arm64 pack must not download on a v7a-only phone.
        assertNull(CodecPack.selectPack(legacy, listOf("armeabi-v7a")))
        // Generic legacy URL (no ABI named) still works as before.
        val generic = legacy.copy(
            codecPackUrl = "https://x.invalid/pack.zip")
        assertNotNull(CodecPack.selectPack(
            generic, listOf("armeabi-v7a")))
    }

    @Test fun panelPacksDecode() {
        val d = com.raddstream.app.network.PanelKnobs.designTokens(
            com.raddstream.app.network.models.PanelControl(),
            codec = com.raddstream.app.network.models.VipCodecConfig(
                enabled = true, packVersion = "1",
                packs = mapOf(
                    "arm64-v8a" to com.raddstream.app.network.models
                        .VipCodecPack(
                            packUrl = "https://x.invalid/a.zip",
                            packSizeBytes = 5922895,
                            packSha256 = "a".repeat(64),
                            packSignature = "c2ln"),
                    // Half pack dropped, unknown ABI dropped.
                    "x86" to com.raddstream.app.network.models
                        .VipCodecPack(packUrl = "https://x.invalid/x.zip"),
                    "riscv64" to com.raddstream.app.network.models
                        .VipCodecPack(
                            packUrl = "https://x.invalid/r.zip",
                            packSizeBytes = 10,
                            packSha256 = "b".repeat(64)),
                )))
        val packs = CodecPack.parsePacks(d.codecPacks)
        assertEquals(1, packs.size)
        assertEquals("arm64-v8a", packs[0].abi)
        assertEquals(5922895L, packs[0].sizeBytes)
    }
}
