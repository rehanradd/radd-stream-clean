package com.raddstream.app.player

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Device flaws 29 Dec 2026: midpoint seek stall + delete dialog freeze. */
class DeviceFlaws20261229Test {

    private fun source(path: String): String =
        (File("src/main/kotlin/$path").takeIf { it.exists() }
            ?: File("App/app/src/main/kotlin/$path")).readText()

    @Test fun seekProxyTruthFromRouteNotResumeOffset() {
        val vm = source("com/raddstream/app/viewmodel/PlayerViewModel.kt")
        // Resume offset alone must not mark a direct print proxied.
        assertTrue(!vm.contains("seekProxyActive = (overrideMs ?: 0L) > 0L\n"))
        assertTrue(vm.contains("it.playback.playUrl?.contains(\"/api/v1/stream\") == true"))
        // Landed seek refunds the hop budget.
        assertTrue(vm.contains("seekHopCount = 0\n                            directSeekReloadUsed = false"))
        // No once-only proactive reload gate for direct prints.
        assertTrue(!vm.contains("if (direct && proactive && directSeekReloadUsed) return false"))
        // Far in-buffer jump on a direct print reloads at target.
        assertTrue(vm.contains("targetMs > bufferedOf(c) + 1_000L || directProgressive"))
    }

    @Test fun mintWarmCopyIdentityAndBoundedPlayJoin() {
        val store = source("com/raddstream/app/player/recipe/MintWarmStore.kt")
        // Full protocol+copy identity, never protocol word alone.
        assertTrue(store.contains("existing.protocolCopyKey,\n                    protocolCopyKey)"))
        val detail = source("com/raddstream/app/viewmodel/DetailViewModel.kt")
        assertTrue(detail.contains(
            "withTimeoutOrNull(20_000L) { holder.deferred.await() }"))
    }

    @Test fun deleteConfirmDeletesOffMainThread() {
        val vm = source("com/raddstream/app/viewmodel/DownloadsViewModel.kt")
        val body = vm.substringAfter("fun removeDownload")
            .substringBefore("fun undoRemove")
        // Row hides first; file/ledger deletion runs on IO so the
        // confirm dialog can paint its dismissal.
        assertTrue(body.indexOf("acknowledgeRemoval") <
            body.indexOf("Dispatchers.IO"))
        assertTrue(body.contains("deviceDownloads.requestRemove(item.id)"))
        assertTrue(body.indexOf("Dispatchers.IO") <
            body.indexOf("deviceDownloads.requestRemove(item.id)"))
    }
}
