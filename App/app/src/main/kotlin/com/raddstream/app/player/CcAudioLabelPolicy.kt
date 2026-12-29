package com.raddstream.app.player

/**
 * 3902 CC sheet + audio-label truth, pure so the sheet (PlayerSheets,
 * another lane's file this round) and the chrome read one rule.
 *
 * CC: the sheet NEVER hides its way out. Whatever the file carries —
 * no subtitle track, tracks still unknown, a custom file loaded — the
 * rows are always, in this order: Off, the tracks (or the honest
 * no-subtitles / still-checking line), Add from device, Search online
 * (with its honest not-ready note until a real source exists), and
 * Subtitle sync / offset. Sync stays visible with no subtitles: the
 * offset is a standing preference the next track inherits, and hiding
 * it made the control undiscoverable exactly when a viewer went
 * looking for it.
 */
object CcSheetPolicy {
    enum class Row { OFF, TRACKS, NO_SUBTITLES, CHECKING, ADD_FROM_DEVICE, SEARCH_ONLINE, SYNC_OFFSET }

    data class Plan(
        val rows: List<Row>,
        /** Off row checked: nothing selected and no custom file loaded. */
        val offSelected: Boolean,
        /** Search-online must show its not-ready note, never fake results. */
        val onlineHonestNote: Boolean,
        /** Sync/offset row visible — always, subtitles or not. */
        val syncVisible: Boolean = true,
        /**
         * 3941 flaw 4: server proved this copy has NO subtitle track
         * (`subtitle_truth=manifest_proven_none`). Only then may the
         * sheet say "No subtitle track in this copy"; unknown truth
         * with no reported tracks is Checking, never none.
         */
        val provenNone: Boolean = false,
        /** Checking budget ran out with no track report: unavailable. */
        val checkingExpired: Boolean = false,
    )

    fun plan(
        tracksKnown: Boolean,
        subtitleTrackCount: Int,
        bundleTrackCount: Int = 0,
        customLoaded: Boolean = false,
        nativeExternalCount: Int = 0,
        selectedSubtitleId: String? = null,
        onlineSearchReady: Boolean = false,
        /** Server file truth for the playing copy; null = unknown. */
        subtitleTruth: String? = null,
        /**
         * APK4643: the Checking budget expired (load alive >30s, no
         * track report). Checking must resolve honestly instead of
         * spinning forever (John Wick sheet >30s, only Off).
         */
        checkingExpired: Boolean = false,
    ): Plan {
        val hasTrack = subtitleTrackCount > 0 || bundleTrackCount > 0 ||
            customLoaded || nativeExternalCount > 0
        val truth = subtitleTruth?.trim()?.lowercase()
            ?.replace('-', '_')?.replace(' ', '_')
        val provenNone = truth in setOf(
            "manifest_proven_none", "proven_none", "none_proven",
            "manifest_none", "no_subtitles_proven",
        )
        val middle = when {
            hasTrack -> Row.TRACKS
            // Proven none is known even before Media3 reports.
            provenNone -> Row.NO_SUBTITLES
            // APK4643: Media3 reports every track group of the
            // playing copy in one report. tracksKnown with no text
            // track is settled — this copy exposes no subtitles,
            // whatever stored truth claimed (stale 8 vs player 7,
            // claimed 52 vs player none). Checking only while no
            // report has landed and the budget is alive.
            tracksKnown -> Row.NO_SUBTITLES
            checkingExpired -> Row.NO_SUBTITLES
            // Unknown reads Checking — never "none" — inside budget.
            else -> Row.CHECKING
        }
        return Plan(
            rows = listOf(
                Row.OFF, middle, Row.ADD_FROM_DEVICE,
                Row.SEARCH_ONLINE, Row.SYNC_OFFSET,
            ),
            // While still checking, Off is not checked either: the
            // English default may yet land a track, and a checked
            // Off would claim a choice nobody made.
            offSelected = selectedSubtitleId == null && !customLoaded &&
                middle != Row.CHECKING,
            onlineHonestNote = !onlineSearchReady,
            provenNone = provenNone && !hasTrack,
            checkingExpired = checkingExpired && !hasTrack && !tracksKnown,
        )
    }
}

/**
 * 3902 audio-label truth (Poison): a language name is printed only on
 * proof. Proof, strongest first:
 *  1. the track itself declares it (language tag, or a human label
 *     naming it — [AudioTrackMatcher.displayAudioName]);
 *  2. the server proved the copy's audio languages
 *     (`audio_languages` from a proven manifest/print) AND there is
 *     exactly one distinct server language for exactly one audio
 *     track, so the assignment cannot be a guess.
 * Owner 25 Dec: audio is never None. A sole unlabeled track is
 * the copy's one sound, so it reads "Original" — never a guessed
 * name (Poison's unlabeled track is not "Hindi" until a track or
 * the server proves Hindi) and never None. Several unlabeled
 * tracks stay "Sound N" — which track is which is unknown, and
 * one word for all of them would hide the choice.
 */
object AudioTrackLabelPolicy {
    fun label(
        /** 1-based position among the audio tracks, for "Sound N". */
        ordinal: Int,
        trackLanguage: String?,
        trackLabel: String?,
        serverAudioLanguages: List<String> = emptyList(),
        audioTrackCount: Int = 1,
    ): String {
        // Resolved label with a distinctness suffix (Hindi (5.1))
        // is already truth; re-resolving would strip the suffix.
        trackLabel?.trim()?.takeIf { it.contains(" (") && !isNumberedFallback(it) }
            ?.let { return it }
        AudioTrackMatcher.displayAudioName(trackLanguage, trackLabel)
            ?.takeIf { !isNumberedFallback(it) }
            ?.let { return it }
        val server = serverAudioLanguages
            .mapNotNull { provenLanguageName(it) }
            .distinctBy { it.lowercase() }
        if (audioTrackCount == 1 && server.size == 1) return server.single()
        if (audioTrackCount == 1) return "Original"
        return "Sound ${ordinal.coerceAtLeast(1)}"
    }

    /** Server spellings ("hi", "hin", "Hindi") → display name; junk → null. */
    fun provenLanguageName(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.lowercase() in setOf("unknown", "n/a", "und", "dual audio", "multi audio")) {
            return null
        }
        return AudioTrackMatcher.displayName(text)
            ?: text.takeIf { it.length > 3 && it.all { c -> c.isLetter() || c == ' ' } }
                ?.replaceFirstChar { it.uppercase() }
    }

    private fun isNumberedFallback(label: String): Boolean =
        Regex("""(?i)^(audio|sound|subtitle)\s+\d+$""").matches(label.trim())
}
