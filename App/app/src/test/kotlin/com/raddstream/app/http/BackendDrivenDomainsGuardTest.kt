package com.raddstream.app.http

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Backend-driven domains (31 Dec 2026 owner rule): host domains,
 * Referers and provider URLs are backend template/recipe data.
 * A host can change domain any time; fixing it must never need
 * an APK. This guard fails if a known host name appears inside
 * a quoted domain/URL literal in main sources. Comments and
 * plain title-filter words (no dot, no scheme) are not logic.
 */
class BackendDrivenDomainsGuardTest {

    private val hostNames = listOf(
        "earnvids", "vidout", "hubcloud", "multimovies", "hdplay4u",
        "vidrift", "vsembed", "streamhg", "mxdrop", "filesunny",
        "todayfiles", "videst", "vidraft", "vidrock", "vidbolt",
        "vixsrc", "vidara", "vstream", "cineverse", "ultramod",
        "insertunit",
    )

    @Test
    fun `no hardcoded host domains in main sources`() {
        var dir: File? = File("").absoluteFile
        var mainDir: File? = null
        while (dir != null && mainDir == null) {
            val candidate = File(dir, "App/app/src/main/kotlin")
            if (candidate.isDirectory) mainDir = candidate
            dir = dir.parentFile
        }
        val root = mainDir ?: error("main kotlin dir not found")
        val quoted = Regex(""""([^"\\]*(?:\\.[^"\\]*)*)"""")
        val offenders = mutableListOf<String>()
        root.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                val code = line.substringBefore("//")
                quoted.findAll(code).forEach { match ->
                    val literal = match.groupValues[1].lowercase()
                    val looksLikeDomainOrUrl =
                        literal.contains("://") ||
                            Regex("""[a-z0-9-]+\.[a-z]{2,}""").containsMatchIn(literal)
                    if (looksLikeDomainOrUrl &&
                        hostNames.any { literal.contains(it) }
                    ) {
                        offenders += "${file.name}:${index + 1}: $literal"
                    }
                }
            }
        }
        assertEquals(
            "host domain hardcoded in app; move to backend template: $offenders",
            emptyList<String>(),
            offenders,
        )
    }
}
