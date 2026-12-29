package com.raddstream.app

import com.raddstream.app.data.CrashRecorder
import java.io.File
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Big crash-safety scan (29 Dec 2026): every scenario that can take
 * the app down without the user doing anything wrong gets a guard,
 * and these pins keep the guards from being edited away.
 */
class CrashSafetyScan20261229Test {

    private fun mainFile(path: String): String =
        File("src/main/kotlin/com/raddstream/app/$path").readText()

    @Test
    fun coroutineHandlerRecordsInsteadOfCrashing() {
        val handler = CrashRecorder.coroutineExceptionHandler("test")
        // Neither a real failure nor normal cancellation may throw
        // out of the handler itself.
        handler.handleException(
            kotlin.coroutines.EmptyCoroutineContext,
            IllegalStateException("boom"),
        )
        handler.handleException(
            kotlin.coroutines.EmptyCoroutineContext,
            CancellationException("normal lifecycle"),
        )
    }

    @Test
    fun longLivedScopesCarryTheSafetyHandler() {
        val scoped = listOf(
            "viewmodel/MintWarmStarter.kt",
            "repository/FavoritesRepository.kt",
            "repository/CatalogRepository.kt",
            "player/recipe/MintWarmStore.kt",
            "player/PlaybackService.kt",
            "di/CacheModule.kt",
            "data/downloads/DownloadService.kt",
            "data/downloads/BootReceiver.kt",
            "data/ServerSettingsRepository.kt",
            "RaddStreamApplication.kt",
        )
        scoped.forEach { path ->
            assertTrue(
                "$path scope lost its crash handler",
                mainFile(path).contains("coroutineExceptionHandler("),
            )
        }
        // No bare unsupervised scope may reappear in the player.
        assertFalse(
            mainFile("viewmodel/PlayerViewModel.kt")
                .contains("CoroutineScope(kotlinx.coroutines.Dispatchers.IO)"),
        )
    }

    @Test
    fun downloadForegroundStartsCannotCrashFromBackground() {
        val service = mainFile("data/downloads/DownloadService.kt")
        assertTrue(service.contains("private fun startSafely"))
        // The only raw foreground start lives inside startSafely.
        assertTrue(
            service.split("ContextCompat.startForegroundService").size - 1 == 1,
        )
        // A refused foreground claim stops the service, never crashes.
        assertTrue(service.contains("download-foreground"))
    }

    @Test
    fun seekNeverGoesPastKnownEnd() {
        assertTrue(
            mainFile("viewmodel/PlayerViewModel.kt")
                .contains("raw.coerceAtMost(knownDurationMs)"),
        )
        assertTrue(
            mainFile("player/PlaybackService.kt")
                .contains("raw.coerceAtMost(seekDur)"),
        )
    }

    @Test
    fun externalIntentsAndWebViewReleaseAreGuarded() {
        assertTrue(
            mainFile("ui/screens/MissingScreens.kt")
                .contains("runCatching { context.startActivity"),
        )
        assertTrue(
            mainFile("ui/screens/EmbedWebViewScreen.kt")
                .contains("view.destroy()"),
        )
    }
}
