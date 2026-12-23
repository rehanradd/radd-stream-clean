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

    private fun goodZip() = zip(
        mapOf(
            "manifest.json" to
                """{"version":1,"kind":"script-bundle"}""",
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
            val v2 = zip(
                mapOf(
                    "manifest.json" to
                        """{"version":2,"kind":"script-bundle"}""",
                    "sample.py" to
                        "r = helper.fetch_metadata()\n" +
                        "helper.report_result(r)\n",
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
}
