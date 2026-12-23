package com.raddstream.app.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelperPackTest {
    private val samplePy =
        "result = helper.check_assigned_link()\n" +
            "helper.report_result(result)\n"
    private val sampleJs =
        "const r = await helper.check_assigned_link();\n" +
            "await helper.report_result(r);\n"

    private fun zip(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, text) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun pack(
        data: ByteArray, version: Int = 1, mode: String = "published",
    ) = HelperPackManifest(
        version = version, url = "https://example.com/pack.zip",
        sha256 = HelperPack.sha256Hex(data), sizeBytes = data.size,
        mode = mode, schedule = "weekly", masterEnabled = true,
    )

    private fun manifest(version: Int, vararg scripts: Pair<String, String>) =
        "{\"version\":" + version + ",\"kind\":\"script-bundle\"," +
            "\"entries\":{" + scripts.joinToString(",") { (n, src) ->
                "\"" + n + "\":\"" + HelperPack.sha256Hex(
                    src.toByteArray(),
                ) + "\""
            } + "}}"

    private fun goodZip() = zip(
        mapOf(
            "manifest.json" to manifest(
                1, "sample.py" to samplePy, "sample.js" to sampleJs,
            ),
            "sample.py" to samplePy, "sample.js" to sampleJs,
        ),
    )

    @Test fun samplePackVerifiesAndRuns() {
        val data = goodZip()
        val m = pack(data)
        val scripts = HelperPack.verifyAndExtract(data, m)
        assertNotNull(scripts)
        assertEquals(samplePy, scripts!!["sample.py"])
        assertEquals(sampleJs, scripts["sample.js"])
        val calls = mutableListOf<String>()
        val host = object : HelperHostApi {
            override fun call(api: String, args: List<Any?>): Any? {
                calls += api
                return mapOf("ok" to true)
            }
        }
        for (entry in listOf("sample.py", "sample.js")) {
            val out = HelperPack.runScript(
                m, entry, scripts.getValue(entry), userOn = true,
                isOwnerTestDevice = false, lastRunMs = 0,
                nowMs = 1_000, host = host,
            )
            assertTrue(entry, out.ran)
        }
        assertTrue(calls.contains("report_result"))
    }

    @Test fun harmfulNativeAndMismatchRefused() {
        val harmful = zip(
            mapOf(
                "manifest.json" to
                    """{"kind":"script-bundle"}""",
                "x.py" to "import os\nhelper.report_result(1)\n",
            ),
        )
        assertNull(HelperPack.verifyAndExtract(harmful, pack(harmful)))
        val native = zip(
            mapOf(
                "manifest.json" to
                    """{"kind":"script-bundle"}""",
                "libpython.so" to "x",
            ),
        )
        assertNull(HelperPack.verifyAndExtract(native, pack(native)))
        val traversal = zip(mapOf("../x.py" to samplePy))
        assertNull(
            HelperPack.verifyAndExtract(traversal, pack(traversal)),
        )
        val data = goodZip()
        assertNull(
            HelperPack.verifyAndExtract(
                data, pack(data).copy(sha256 = "0".repeat(64)),
            ),
        )
        assertNull(
            HelperPack.verifyAndExtract(
                data, pack(data).copy(sizeBytes = data.size + 1),
            ),
        )
        assertEquals(
            "kind_refused",
            HelperPack.validate(pack(data).copy(kind = "python-engine")),
        )
        assertEquals(
            "url_refused",
            HelperPack.validate(
                pack(data).copy(url = "http://example.com/p.zip"),
            ),
        )
    }

    @Test fun defaultOffZeroAccess() {
        val data = goodZip()
        val m = pack(data)
        // Master OFF / kill: config sends no pack at all.
        assertNull(HelperPack.fromConfig(mapOf("master_enabled" to false)))
        assertNull(
            HelperPack.fromConfig(
                mapOf(
                    "master_enabled" to true, "kill_switch" to true,
                    "pack" to mapOf("version" to 1),
                ),
            ),
        )
        val parsed = HelperPack.fromConfig(
            mapOf(
                "master_enabled" to true,
                "pack" to mapOf(
                    "version" to 1, "url" to m.url,
                    "sha256" to m.sha256, "size_bytes" to m.sizeBytes,
                    "kind" to "script-bundle", "mode" to "published",
                    "schedule" to "weekly",
                ),
            ),
        )
        assertNotNull(parsed)
        // User OFF: no download/run. Test mode: owner only.
        assertEquals(
            "user_off",
            HelperPack.refuseReason(m, false, false, 0, 1_000),
        )
        assertEquals(
            "test_owner_only",
            HelperPack.refuseReason(
                pack(data, mode = "test"), true, false, 0, 1_000,
            ),
        )
        assertNull(HelperPack.refuseReason(m, true, false, 0, 1_000))
        // Weekly schedule gate, no battery/wifi inputs exist.
        assertEquals(
            "not_scheduled",
            HelperPack.refuseReason(m, true, false, 1_000, 2_000),
        )
    }

    @Test fun storeInstallRollbackDelete() {
        val dir = Files.createTempDirectory("helperpack").toFile()
        try {
            val store = HelperPackStore(File(dir, "pack"))
            val v1 = goodZip()
            assertTrue(store.install(pack(v1, 1), v1))
            assertEquals(1, store.installedVersion())
            assertEquals(samplePy, store.scripts()["sample.py"])
            val v2src = "r = helper.fetch_metadata()\n" +
                "helper.report_result(r)\n"
            val v2 = zip(
                mapOf(
                    "manifest.json" to manifest(2, "sample.py" to v2src),
                    "sample.py" to v2src,
                ),
            )
            assertTrue(store.install(pack(v2, 2), v2))
            assertEquals(2, store.installedVersion())
            assertTrue(store.rollback())
            assertEquals(1, store.installedVersion())
            assertEquals(samplePy, store.scripts()["sample.py"])
            // Bad sha installs nothing.
            assertFalse(
                store.install(
                    pack(v1, 3).copy(sha256 = "0".repeat(64)), v1,
                ),
            )
            assertEquals(1, store.installedVersion())
            store.deleteAll()
            assertEquals(0, store.installedVersion())
            assertTrue(store.scripts().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun syncDefaultOffAndUserOffDeleteZeroAccess() {
        val dir = Files.createTempDirectory("pack").toFile()
        val store = HelperPackStore(dir)
        val data = goodZip()
        val m = pack(data)
        // User ON + published pin installs verified pack.
        assertEquals("installed", HelperPackSync.sync(
            store, m, userOn = true, isOwnerTestDevice = false,
        ) { data })
        assertEquals(1, store.installedVersion())
        // Same version: ready, no second download.
        assertEquals("ready", HelperPackSync.sync(
            store, m, userOn = true, isOwnerTestDevice = false,
        ) { throw AssertionError("must not download") })
        // User OFF deletes everything (zero access).
        assertEquals("user_off_deleted", HelperPackSync.sync(
            store, m, userOn = false, isOwnerTestDevice = false,
        ) { data })
        assertEquals(0, store.installedVersion())
        assertTrue(store.scripts().isEmpty())
        // Admin OFF / no pack: off, nothing downloaded.
        assertEquals("off", HelperPackSync.sync(
            store, null, userOn = true, isOwnerTestDevice = false,
        ) { throw AssertionError("must not download") })
    }

    @Test fun syncRefusesHarmfulAndTestPackNonOwner() {
        val dir = Files.createTempDirectory("pack2").toFile()
        val store = HelperPackStore(dir)
        val harmful = zip(mapOf(
            "manifest.json" to "{\"kind\":\"script-bundle\"}",
            "x.py" to "import os\nhelper.report_result(1)\n",
        ))
        assertEquals("install_refused", HelperPackSync.sync(
            store, pack(harmful), userOn = true,
            isOwnerTestDevice = false,
        ) { harmful })
        assertEquals(0, store.installedVersion())
        // Test pack: non-owner refused before download; owner also
        // needs user Helper ON (download only after user ON).
        val data = goodZip()
        val testPack = pack(data, mode = "test")
        assertEquals("test_owner_only", HelperPackSync.sync(
            store, testPack, userOn = true, isOwnerTestDevice = false,
        ) { throw AssertionError("must not download") })
        assertEquals("user_off", HelperPackSync.sync(
            store, testPack, userOn = false, isOwnerTestDevice = true,
        ) { throw AssertionError("must not download") })
        assertEquals("installed", HelperPackSync.sync(
            store, testPack, userOn = true, isOwnerTestDevice = true,
        ) { data })
    }

    @Test fun manifestBindingAndZipBombRefused() {
        // Script not listed in manifest / wrong hash / wrong version.
        val unlisted = zip(mapOf(
            "manifest.json" to manifest(1, "sample.py" to samplePy),
            "sample.py" to samplePy, "sample.js" to sampleJs,
        ))
        assertNull(HelperPack.verifyAndExtract(unlisted, pack(unlisted)))
        val wrongVer = zip(mapOf(
            "manifest.json" to manifest(9, "sample.py" to samplePy),
            "sample.py" to samplePy,
        ))
        assertNull(HelperPack.verifyAndExtract(wrongVer, pack(wrongVer)))
        val noManifest = zip(mapOf("sample.py" to samplePy))
        assertNull(
            HelperPack.verifyAndExtract(noManifest, pack(noManifest)),
        )
        // Oversize entry (zip-bomb shape) refused by capped read.
        val big = zip(mapOf(
            "manifest.json" to manifest(1, "sample.py" to samplePy),
            "sample.py" to "x".repeat(200_000),
        ))
        assertNull(HelperPack.verifyAndExtract(big, pack(big)))
        // Bad signature format refused; good format carried through.
        val data = goodZip()
        assertEquals(
            "signature_refused",
            HelperPack.validate(pack(data).copy(signature = "zz")),
        )
        assertNull(
            HelperPack.validate(pack(data).copy(signature = "a".repeat(64))),
        )
        // min_app_version enforced when real version is passed.
        assertEquals(
            "app_too_old",
            HelperPack.refuseReason(
                pack(data).copy(minAppVersion = 5000),
                true, false, 0, 1_000, appVersion = 4192,
            ),
        )
    }

    @Test fun syncPanelRollbackUsesLocalPrevious() {
        val dir = Files.createTempDirectory("pack3").toFile()
        val store = HelperPackStore(dir)
        val v1 = goodZip()
        assertEquals("installed", HelperPackSync.sync(
            store, pack(v1, 1), userOn = true,
            isOwnerTestDevice = false,
        ) { v1 })
        val v2src = "r = helper.fetch_metadata()\n" +
            "helper.report_result(r)\n"
        val v2 = zip(mapOf(
            "manifest.json" to manifest(2, "sample.py" to v2src),
            "sample.py" to v2src,
        ))
        assertEquals("installed", HelperPackSync.sync(
            store, pack(v2, 2), userOn = true,
            isOwnerTestDevice = false,
        ) { v2 })
        assertEquals(2, store.installedVersion())
        // Panel rolls back to v1; old URL dead -> local previous used.
        assertEquals("rolled_back", HelperPackSync.sync(
            store, pack(v1, 1), userOn = true,
            isOwnerTestDevice = false,
        ) { null })
        assertEquals(1, store.installedVersion())
        assertEquals(samplePy, store.scripts()["sample.py"])
    }

    @Test fun manifestFromConfigGates() {
        val data = goodZip()
        val pin = com.raddstream.app.network.models.VipHelperPack(
            version = 1, url = "https://example.com/pack.zip",
            sha256 = HelperPack.sha256Hex(data), sizeBytes = data.size,
            kind = "script-bundle", mode = "published",
            schedule = "monthly",
        )
        fun cfg(master: Boolean?, kill: Boolean?) =
            com.raddstream.app.network.models.VipHelperConfig(
                enabled = master, masterEnabled = master,
                killSwitch = kill, pack = pin,
            )
        // Default OFF / kill = null manifest = zero access.
        assertNull(HelperPack.manifestFrom(cfg(false, false)))
        assertNull(HelperPack.manifestFrom(cfg(true, true)))
        assertNull(HelperPack.manifestFrom(null))
        val m = HelperPack.manifestFrom(cfg(true, false))
        assertNotNull(m)
        assertEquals("monthly", m!!.schedule)
    }
}
