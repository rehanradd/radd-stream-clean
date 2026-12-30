package com.raddstream.app

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Zero-sample rule (29-30 Dec 2026): the Resolve/Press sample
 * field-test harness was deleted from the main source set — real
 * catalog only, no sample logic in any build. This pin fails if
 * the harness package, its routes, its Settings rows or its
 * strings come back.
 */
class ZeroSampleHarnessTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found above ${File("").absolutePath}")
    }

    @Test
    fun `sample harness package and routes stay deleted`() {
        val mainKotlin = File(
            repoRoot,
            "App/app/src/main/kotlin/com/raddstream/app",
        )
        assertFalse(
            "resolve/ sample harness package is back in main",
            File(mainKotlin, "resolve").exists(),
        )
        val banned = listOf(
            "ResolveTestScreen",
            "PressTestScreen",
            "onOpenResolveTest",
            "onOpenPressTest",
            "resolve_test_",
            "press_test_",
        )
        val offenders = mutableListOf<String>()
        File(repoRoot, "App/app/src/main").walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .forEach { file ->
                val text = file.readText()
                banned.forEach { token ->
                    if (text.contains(token)) {
                        offenders += "${file.name}: $token"
                    }
                }
            }
        assertTrue(
            "sample harness tokens back in main:\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
