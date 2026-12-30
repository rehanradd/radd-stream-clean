package com.raddstream.app.viewmodel

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 30 Dec 2026: two return/retry flaws.
 *
 * A) Search/Browse put `cachedIn` INSIDE `flatMapLatest`, so returning
 * from Detail re-collected a cold combine, built a brand-new Pager and
 * the list rebuilt from page 1 (scroll + loaded pages lost). cachedIn
 * must wrap the whole flatMapLatest chain so the last PagingData
 * replays, while a query/filter/sort change still switches Pagers.
 *
 * B) Downloads' load-error path emitted `emptyList()` right after
 * setting `loadError`; that emission ran the collect, which cleared
 * the error in the same breath — Retry never showed and `refresh()`
 * (which only re-collects when loadError != null) could never retry.
 * The error must stay until a retry succeeds or fails again, and
 * refresh() must not clear it up front.
 */
class PagingCacheDownloadsRetryGuardTest {

    private val repoRoot: File by lazy {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "brand.properties").isFile) return@lazy dir
            dir = dir.parentFile
        }
        error("brand.properties not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue(it.isFile) }.readText()

    private fun assertCachedInOutsideFlatMapLatest(vm: String) {
        val paging = vm.substringAfter("val pagingData")
        val flatMap = paging.indexOf(".flatMapLatest")
        val cachedIn = paging.indexOf(".cachedIn(viewModelScope)")
        assertTrue("flatMapLatest present", flatMap >= 0)
        assertTrue("cachedIn present", cachedIn > flatMap)
        // The flatMapLatest lambda must CLOSE before cachedIn: the
        // chain reads `... }\n        .cachedIn(viewModelScope)`, never
        // `.cachedIn(viewModelScope)\n        }` (inside the lambda).
        assertTrue(
            paging.contains("\n        }\n        // cachedIn OUTSIDE flatMapLatest") ||
                paging.contains("\n        }\n        .cachedIn(viewModelScope)"),
        )
        assertFalse(paging.contains(".cachedIn(viewModelScope)\n        }"))
        // Exactly one cachedIn in the paging chain — no second cache
        // left inside the lambda.
        assertTrue(paging.split(".cachedIn(viewModelScope)").size - 1 == 1)
    }

    @Test
    fun `search paging survives return from detail`() {
        assertCachedInOutsideFlatMapLatest(
            source("App/app/src/main/kotlin/com/raddstream/app/viewmodel/SearchViewModel.kt"),
        )
    }

    @Test
    fun `browse paging survives return from detail`() {
        assertCachedInOutsideFlatMapLatest(
            source("App/app/src/main/kotlin/com/raddstream/app/viewmodel/BrowseViewModel.kt"),
        )
    }

    @Test
    fun `downloads load error stays and retry re-collects`() {
        val vm = source(
            "App/app/src/main/kotlin/com/raddstream/app/viewmodel/DownloadsViewModel.kt",
        )
        val collectTasks = vm.substringAfter("private fun collectTasks()")
            .substringBefore("\n    init {")
        // Error is set on failure...
        assertTrue(collectTasks.contains("loadError = \"Downloads did not load. Try again.\""))
        // ...and NOT erased by a trailing empty emission.
        assertFalse(collectTasks.contains("emit(emptyList())"))
        // Success is the path that clears the error.
        assertTrue(collectTasks.contains("loadError = null"))
        // Tasks side counts as answered-with-error, so isLoading
        // cannot flip back on and hide the error.
        assertTrue(collectTasks.contains("seenTasksEmission = true"))

        val refresh = vm.substringAfter("fun refresh()")
            .substringBefore("private fun reprojectKeeps()")
        // Retry (the error state's button calls refresh) re-collects.
        assertTrue(refresh.contains("if (_uiState.value.loadError != null) collectTasks()"))
        // Refresh does not clear the error before the retry answers.
        assertFalse(refresh.contains("loadError = null"))
    }
}
