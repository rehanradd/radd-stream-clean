package com.raddstream.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raddstream.app.R
import com.raddstream.app.ui.components.premiumRules
import com.raddstream.app.ui.components.premiumViewerIsVip
import com.raddstream.app.ui.theme.LocalAppDesign
import com.raddstream.app.viewmodel.PremiumLockPolicy
import com.raddstream.app.player.AutoLabelTruth
import com.raddstream.app.player.AudioTrackLabelPolicy
import com.raddstream.app.player.AudioTrackMatcher
import com.raddstream.app.player.AudioTrackPolicy
import com.raddstream.app.player.DecoderMode
import com.raddstream.app.player.dedupeTrackRows
import com.raddstream.app.player.GestureMapper
import com.raddstream.app.player.PlayerUiState
import com.raddstream.app.player.QualityMode
import com.raddstream.app.player.audio.EQ_GAIN_MAX_DB
import com.raddstream.app.player.audio.EQ_GAIN_MIN_DB
import com.raddstream.app.player.audio.EqPresets
import com.raddstream.app.player.QualityOption
import com.raddstream.app.player.SleepMode
import com.raddstream.app.player.SleepTimerState
import com.raddstream.app.player.TrackUiOption
import com.raddstream.app.player.StartDeadline
import com.raddstream.app.player.SubtitleColor
import com.raddstream.app.player.SubtitleEdge
import com.raddstream.app.player.SubtitleFont
import com.raddstream.app.player.subtitles.AudioOffset
import com.raddstream.app.player.subtitles.SubtitleOffset
import com.raddstream.app.player.trackLabelSuffix
import com.raddstream.app.ui.components.CatalogImage
import com.raddstream.app.ui.layout.CardGeometry
import com.raddstream.app.ui.theme.MxBlue
import com.raddstream.app.ui.theme.RaddTokens
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.ui.theme.paint
import androidx.compose.ui.text.font.FontFamily
import com.raddstream.app.viewmodel.PlayerViewModel
import com.raddstream.app.viewmodel.formatTime
import com.raddstream.app.viewmodel.isPreparedSuccessor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt


// ── Sheets ─────────────────────────────────────────────────────────────────────

/**
 * The playback-speed sheet (Stitch popups mockup): a bottom sheet with
 * a drag handle (ModalBottomSheet's own, via PlayerSheet), a title with
 * an X, and the six speeds as vertical rows — the current one jade with
 * a check. The old horizontal chip strip is gone. The speed itself is
 * untouched: it still resets to 1.0 per title, and the 2× boost note
 * stays below the rows.
 */
/**
 * One track row's words (launch fix, 13 Dec 2026): the clean language
 * name, and — for a track this device cannot decode — that fact in the
 * label itself. Such rows also render disabled at every call site:
 * picking an unsupported audio track used to install an override
 * Media3 could not play, so the sheet checked a language while the
 * sound stayed on the old one (or went silent).
 */
@Composable
private fun trackRowLabel(
    track: TrackUiOption,
    ordinal: Int = 1,
    audioTrackCount: Int = 1,
    serverAudioLanguages: List<String> = emptyList(),
): String {
    // Owner 25 Dec: audio never None — a sole unlabeled track
    // reads Original, several unlabeled tracks read Sound N, a
    // proven language reads its name. Never a guessed dub.
    val name = AudioTrackLabelPolicy.label(
        ordinal = ordinal,
        trackLanguage = track.language,
        trackLabel = track.label,
        serverAudioLanguages = serverAudioLanguages,
        audioTrackCount = audioTrackCount,
    )
    // Full label: keep the 5.1 / Stereo / Commentary suffix that
    // tells two same-language rows apart, unless the name has it.
    val suffix = trackLabelSuffix(track)
    val full = if (suffix.isEmpty() || name.contains(suffix.trim())) name else name + suffix
    return if (track.supported) {
        full
    } else {
        stringResource(R.string.player_track_unsupported_label, full)
    }
}

/**
 * 3902 tracks tri-state: Checking only while inventory is genuinely
 * unknown and the load is still alive; a give-up/error/timeout (or a
 * known-empty report) is Unavailable — sheets must never say
 * Checking forever over a dead copy.
 */
internal enum class TrackInventoryUi { CHECKING, AVAILABLE, UNAVAILABLE }

internal fun trackInventoryUi(
    tracksKnown: Boolean,
    trackCount: Int,
    terminal: Boolean,
): TrackInventoryUi = when {
    trackCount > 0 -> TrackInventoryUi.AVAILABLE
    tracksKnown || terminal -> TrackInventoryUi.UNAVAILABLE
    else -> TrackInventoryUi.CHECKING
}

/** Terminal load state for [trackInventoryUi] — give-up/error/timeout. */
internal fun tracksTerminal(state: PlayerUiState): Boolean =
    state.giveUp != null || state.deadlineGiveUp || state.connectionError != null


/**
 * Lane SHEETS/HOME: rows the subtitle sheet actually paints. One Off
 * is the only "none" state — a separate None line under a checked Off
 * said the same thing twice — and Search online is dropped until a
 * real source exists (a row whose tap only explains itself is dead).
 * Pure so the painted set is testable without a composition.
 */
internal fun visibleCcRows(
    rows: List<com.raddstream.app.player.CcSheetPolicy.Row>,
): List<com.raddstream.app.player.CcSheetPolicy.Row> = rows.filter {
    it != com.raddstream.app.player.CcSheetPolicy.Row.NO_SUBTITLES &&
        it != com.raddstream.app.player.CcSheetPolicy.Row.SEARCH_ONLINE
}

/** Appearance/sync controls exist only while a subtitle is on. Pure. */
internal fun subtitleAppearanceVisible(
    checkedTrackId: String?,
    selectedBundleId: String?,
    customLoaded: Boolean,
    nativeExternalCount: Int,
): Boolean = checkedTrackId != null || selectedBundleId != null ||
    customLoaded || nativeExternalCount > 0

/**
 * Audio rows: the viewer's preferred language first, their fallback
 * second, everything else in muxer order (stable). Ordinals ride
 * along so "Sound N" keeps naming the track, not its new seat. Pure.
 */
internal fun <T> orderAudioRowsPreferredFirst(
    rows: List<T>,
    preferredLanguage: String?,
    fallbackLanguage: String?,
    languageOf: (T) -> String?,
    labelOf: (T) -> String,
): List<T> {
    val preferred = AudioTrackMatcher.canonicalLanguageCode(preferredLanguage)
    val fallback = AudioTrackMatcher.canonicalLanguageCode(fallbackLanguage)
    if (preferred == null && fallback == null) return rows
    fun rank(row: T): Int {
        val code = AudioTrackMatcher.canonicalLanguageCode(languageOf(row))
            ?: AudioTrackMatcher.canonicalLanguageCode(labelOf(row))
        return when {
            code != null && code == preferred -> 0
            code != null && code == fallback -> 1
            else -> 2
        }
    }
    return rows.sortedBy { rank(it) }
}

/** Quality size slot: measured size, else Checking only inside its
 *  budget — after the timeout the slot is empty, never Checking
 *  forever over a size nobody is still measuring. Pure. */
internal fun qualitySizeCheckingExpired(
    sheetOpenMs: Long,
    startElapsedMs: Long,
    terminal: Boolean,
): Boolean = terminal || sheetOpenMs >= QUALITY_SIZE_CHECKING_TIMEOUT_MS ||
    startElapsedMs >= 30_000L

internal const val QUALITY_SIZE_CHECKING_TIMEOUT_MS = 10_000L

/** 3902 queue Next row: ready / checking / proven none / not a series. */
internal enum class QueueNextUi { READY, CHECKING, NONE, HIDDEN }

internal fun queueNextUi(
    isSeriesScope: Boolean,
    currentSeason: Int,
    currentEpisode: Int,
    hasNextEpisode: Boolean?,
    nextSeason: Int?,
    nextEpisode: Int?,
): QueueNextUi {
    val ready = nextSeason != null && nextEpisode != null &&
        hasNextEpisode != false &&
        (currentEpisode <= 0 || isPreparedSuccessor(
            currentSeason, currentEpisode, nextSeason, nextEpisode,
        ))
    return when {
        ready -> QueueNextUi.READY
        !isSeriesScope && currentEpisode <= 0 -> QueueNextUi.HIDDEN
        hasNextEpisode == false -> QueueNextUi.NONE
        // Unknown, or a stale Next the VM has not cleared yet: the
        // honest row is Checking, never the stale episode as Next.
        else -> QueueNextUi.CHECKING
    }
}

/**
 * "Now · S1 E2 · Title" / "Next · S1 E3" — S/E always named when known.
 * The helper owns no word of its own: the caller feeds it the prefix and
 * the S/E label already formatted from resources (PlayerChromeCopyTest),
 * so the joining rule stays JVM-testable without a Context.
 */
internal fun queueEpisodeLabel(
    prefix: String,
    seasonEpisode: String?,
    title: String?,
): String {
    val parts = mutableListOf(prefix)
    seasonEpisode?.takeIf { it.isNotBlank() }?.let { parts += it }
    title?.takeIf { it.isNotBlank() }?.let { parts += it }
    return parts.joinToString(" · ")
}

/**
 * Playlist opens AT the playing episode, not at E1: a long season
 * (100+ rows) buried the selected row far below the fold and the
 * viewer had to hunt for where they were. Unknown current opens
 * at the top. Pure.
 */
internal fun queueInitialIndex(seasonEpisodes: List<Int>, currentEpisode: Int): Int =
    seasonEpisodes.indexOf(currentEpisode).coerceAtLeast(0)

/** The S/E word for a queue row, from resources; null when unknown. */
@Composable
private fun queueSeasonEpisodeLabel(season: Int?, episode: Int?): String? = when {
    season != null && season > 0 && episode != null && episode > 0 ->
        stringResource(R.string.player_season_episode, season, episode)
    episode != null && episode > 0 ->
        stringResource(R.string.player_episode_short, episode)
    else -> null
}

@Composable
internal fun SpeedSheet(state: PlayerUiState, vm: PlayerViewModel) {
    // Slider drag position while held; null at rest. The thumb
    // follows the finger and the preset grid checks the snapped
    // target; the speed itself commits once, on release. Feeding
    // the snapped value straight back as the thumb (the old wiring)
    // parked the thumb up to half a preset gap away from the
    // finger — 2.9x under the thumb, 3x on the track — and fired
    // a setSpeed toast at every preset crossing mid-drag.
    var speedDragValue by remember { mutableStateOf<Float?>(null) }
    val shownSpeed = speedDragValue ?: state.pendingSpeed ?: state.speed
    PlayerSheet(onDismiss = { vm.hideSpeedSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(stringResource(R.string.player_speed_title), onDismiss = { vm.hideSpeedSheet() })
            // Spacious pass: the six speeds as a 3×2 grid of 48dp cells —
            // the same jade-fill + check language as QualityRow — instead
            // of six stacked 56dp rows. A pick still closes the sheet.
            GestureMapper.SHEET_PRESETS.chunked(4).forEach { row ->
                SheetSegmentedRow(
                    cells = row.map { preset ->
                        SheetSegmentedCell(
                            label = stringResource(R.string.player_speed_short, preset),
                            selected = speedPresetSelected(shownSpeed, speedDragValue != null, preset),
                        ) { vm.setSpeed(preset); vm.hideSpeedSheet() }
                    },
                )
            }
            // MX speed slider 0.25x–4x under the preset grid.
            Slider(
                value = shownSpeed,
                onValueChange = { speedDragValue = it },
                onValueChangeFinished = {
                    speedDragValue?.let { vm.setSpeed(GestureMapper.snapSpeed(it)) }
                    speedDragValue = null
                },
                valueRange = 0.25f..4f,
                colors = SliderDefaults.colors(
                    thumbColor = MxBlue, activeTrackColor = MxBlue,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                ),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.player_boost_note),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = brandSp(12),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/** MX decoder dialog: HW / HW+ / SW radios, square translucent panel. */
@Composable
internal fun DecoderSheet(state: PlayerUiState, vm: PlayerViewModel) {
    PlayerSheet(onDismiss = { vm.hideDecoderSheet() }) {
        Column(Modifier.padding(bottom = 12.dp)) {
            SheetTitle(stringResource(R.string.player_decoder_title), onDismiss = { vm.hideDecoderSheet() })
            DecoderMode.entries.forEach { mode ->
                SheetRow(
                    label = when (mode) {
                        DecoderMode.HARDWARE -> stringResource(R.string.player_decoder_hw_row)
                        DecoderMode.HARDWARE_PLUS -> stringResource(R.string.player_decoder_hw_plus_row)
                        DecoderMode.SOFTWARE -> stringResource(R.string.player_decoder_sw_row)
                    },
                    selected = state.decoderMode == mode,
                ) { vm.setDecoderMode(mode) }
            }
        }
    }
}

/** MX Playing Queue: ALL season episodes in order, current selected in place. */
@Composable
internal fun QueueSheet(state: PlayerUiState, vm: PlayerViewModel) {
    LaunchedEffect(state.currentSeason, state.currentEpisode) { vm.loadSeasonPlaylist() }
    PlayerSheet(onDismiss = { vm.hideQueueSheet() }) {
        Column(Modifier.padding(bottom = 12.dp)) {
            val coverage = state.activeRendition?.coverage?.episodes.orEmpty()
            val coverageByNumber = coverage.associateBy { it.number }
            // Season list union this file's episodes: a pack/range file
            // never hides the rest of the season (30 Dec 2026).
            val seasonEpisodes = (state.seasonEpisodes + coverage.map { it.number })
                .filter { it > 0 }.distinct().sorted()
            val currentEpisode = state.currentEpisode.takeIf { it > 0 }
                ?: state.activeRendition?.coverage?.ordinal ?: 0
            SheetTitle(
                if (seasonEpisodes.isNotEmpty()) {
                    stringResource(R.string.player_now_playing_count, seasonEpisodes.size)
                } else {
                    stringResource(R.string.player_now_playing)
                },
                onDismiss = { vm.hideQueueSheet() },
            )
            if (seasonEpisodes.isNotEmpty()) {
                // Lazy + opens at the current episode: the old
                // scrolling Column composed every row of a long
                // season at once and always opened at E1, so the
                // selected episode sat far below the fold. The
                // list state is keyed on the list itself: the
                // season list lands async after the sheet opens,
                // and an episode switch while it is up re-seats
                // on the new current row. Same rows, same look.
                val rowsMax = (LocalConfiguration.current.screenHeightDp * 0.82f)
                    .coerceAtLeast(192f).dp
                val listState = remember(seasonEpisodes, currentEpisode) {
                    LazyListState(
                        firstVisibleItemIndex = queueInitialIndex(
                            seasonEpisodes, currentEpisode,
                        ),
                        firstVisibleItemScrollOffset = 0,
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = rowsMax),
                ) {
                    items(seasonEpisodes, key = { it }) { ep ->
                        val inFile = coverageByNumber[ep]
                        SheetRow(
                            label = queueEpisodeLabel(
                                prefix = stringResource(R.string.player_episode_label, ep),
                                seasonEpisode = queueSeasonEpisodeLabel(state.currentSeason, ep),
                                title = if (ep == currentEpisode) state.pendingTitle else null,
                            ),
                            selected = ep == currentEpisode,
                            thumbUrl = if (ep == currentEpisode) state.posterUrl else null,
                        ) {
                            vm.hideQueueSheet()
                            when {
                                ep == currentEpisode -> Unit
                                inFile?.offsetSeconds != null ->
                                    vm.seekTo(inFile.offsetSeconds * 1000L, immediate = true)
                                else -> vm.requestEpisode(ep)
                            }
                        }
                    }
                    val shufflePool = coverage.filter {
                        it.offsetSeconds != null && it.number != currentEpisode
                    }
                    if (shufflePool.isNotEmpty()) {
                        item(key = "shuffle") {
                            SheetRow(label = stringResource(R.string.player_shuffle)) {
                                shufflePool.random().offsetSeconds?.let { vm.seekTo(it * 1000L, immediate = true) }
                                vm.hideQueueSheet()
                            }
                        }
                    }
                }
            } else {
                // No season list known yet: Now/Next rows always name
                // S/E when known, Next exists in every series state.
                SheetRow(
                    label = queueEpisodeLabel(
                        prefix = stringResource(R.string.player_queue_now),
                        seasonEpisode = queueSeasonEpisodeLabel(
                            state.currentSeason, state.currentEpisode,
                        ),
                        title = state.pendingTitle,
                    ),
                    selected = true,
                    thumbUrl = state.posterUrl,
                ) { vm.hideQueueSheet() }
                when (queueNextUi(
                    isSeriesScope = state.isSeriesScope,
                    currentSeason = state.currentSeason,
                    currentEpisode = state.currentEpisode,
                    hasNextEpisode = state.hasNextEpisode,
                    nextSeason = state.nextEpisodeSeason,
                    nextEpisode = state.nextEpisodeEpisode,
                )) {
                    QueueNextUi.READY -> SheetRow(
                        label = queueEpisodeLabel(
                            prefix = stringResource(R.string.player_queue_next),
                            seasonEpisode = queueSeasonEpisodeLabel(
                                state.nextEpisodeSeason, state.nextEpisodeEpisode,
                            ),
                            title = state.nextEpisodeTitle
                                ?.takeIf { it.isNotBlank() && it != state.pendingTitle },
                        ),
                    ) {
                        vm.hideQueueSheet()
                        vm.requestNextEpisode()
                    }
                    QueueNextUi.CHECKING -> SheetRow(
                        label = stringResource(R.string.player_queue_next_checking),
                        enabled = false,
                    ) { }
                    QueueNextUi.NONE -> SheetRow(
                        label = stringResource(R.string.player_queue_next_none),
                        enabled = false,
                    ) { }
                    QueueNextUi.HIDDEN -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QualitySheet(state: PlayerUiState, vm: PlayerViewModel) {
    // Visual overhaul (13 Dec 2026): compact rows — quality label + file
    // size only, one line each. No cost/format/variant prose, no note;
    // the check marks the playing choice. Data Saver keeps its switch
    // (also in Settings) as a single label row.
    PlayerSheet(onDismiss = { vm.hideQualitySheet() }) {
        // Bounded + sticky: title and Data Saver stay put, only the
        // rung rows scroll. Rows cap is a share of screen height so
        // landscape (short screen) never cuts 480p below the panel
        // while title/Data Saver stay visible; portrait keeps 360dp.
        val screenH = LocalConfiguration.current.screenHeightDp
        val rowsMax = minOf(360f, screenH * 0.52f).coerceAtLeast(144f).dp
        // Size Checking has a budget: 10s from sheet open (or a
        // terminal/30s-old load at once), then the slot empties.
        var sizeCheckingExpired by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(QUALITY_SIZE_CHECKING_TIMEOUT_MS)
            sizeCheckingExpired = true
        }
        val sizeExpired = qualitySizeCheckingExpired(
            sheetOpenMs = if (sizeCheckingExpired) QUALITY_SIZE_CHECKING_TIMEOUT_MS else 0L,
            startElapsedMs = state.startElapsedMs,
            terminal = tracksTerminal(state),
        )
        val premiumDesign = LocalAppDesign.current
        val premiumIsVip = premiumViewerIsVip()
        fun bandLocked(band: String?): Boolean = PremiumLockPolicy.qualityLocked(
            premiumDesign.premiumEnabled, premiumIsVip,
            premiumDesign.premiumForAll, premiumDesign.premiumRules(), band)
        Column(Modifier.padding(bottom = 12.dp)) {
            SheetTitle(stringResource(R.string.player_quality_title), onDismiss = { vm.hideQualitySheet() })
            // Exact/Smooth toggle (2 Jan 2027): only addition to
            // this sheet. Smooth = pick is a cap, starts fast and
            // climbs; Exact = only the pick, may stall. Auto row
            // below is unchanged and ignores the mode.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    QualityMode.SMOOTH to stringResource(R.string.player_quality_smooth),
                    QualityMode.EXACT to stringResource(R.string.player_quality_exact),
                ).forEach { (mode, label) ->
                    val selected = state.qualityMode == mode
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MxBlue.copy(alpha = 0.16f)
                                else Color.White.copy(alpha = 0.05f),
                            )
                            .border(
                                1.dp,
                                if (selected) MxBlue else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickableNoRipple { vm.setQualityMode(mode) }
                            .semantics {
                                contentDescription = label
                                this.selected = selected
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (selected) MxBlue else Color.White.copy(alpha = 0.75f),
                            fontSize = brandSp(14),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
            Text(
                stringResource(
                    if (state.qualityMode == QualityMode.SMOOTH) {
                        R.string.player_quality_smooth_note
                    } else {
                        R.string.player_quality_exact_note
                    },
                ),
                color = Color.White.copy(alpha = 0.65f),
                fontSize = brandSp(12),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
            Column(
                Modifier
                    .heightIn(max = rowsMax)
                    .verticalScroll(rememberScrollState()),
            ) {
                QualityRow(
                    title = if (state.qualityAuto) state.qualityChoiceLabel ?: stringResource(R.string.player_quality_auto) else stringResource(R.string.player_quality_auto),
                    sizeText = stringResource(R.string.player_quality_auto_note),
                    selected = state.pendingQualityBand?.equals("auto", ignoreCase = true)
                        ?: state.qualityAuto,
                    badgeText = playerQualityBadge(isAuto = true, bandLabel = "auto", dataSaver = state.dataSaver, cappedStart = state.dataSaverCappedStart, onWifi = state.onWifi)?.let { if (it == "DATA_SAVER") stringResource(R.string.player_quality_data_saver) else it },
                    onClick = { vm.selectQualityBand("auto") },
                )
                // One row per rung with an honest label (real band, else
                // "Version N" — never the title, never a fabricated
                // resolution). Same set canSwitchQuality counts.
                state.qualitySheetRows.forEach { (rung, label) ->
                    QualityRow(
                        // 3849: rung + host, so Change quality shows which
                        // host each copy is on. Crown = Premium-locked rung.
                        title = if (bandLocked(rung.band)) "$label \u265b" else label,
                        // Honest size, else the plain unknown — same
                        // words as the Detail download cards.
                        sizeText = rung.sizeBytes?.takeIf { it >= 1_000_000 }
                            ?.let { "≈ " + QualityOption.formatBytes(it) }
                            ?: if (sizeExpired) null
                            else stringResource(R.string.player_quality_size_checking),
                        badgeText = if (bandLocked(rung.band)) "Premium" else playerQualityBadge(isAuto = false, bandLabel = label, dataSaver = state.dataSaver, cappedStart = state.dataSaverCappedStart, onWifi = state.onWifi)?.let { if (it == "DATA_SAVER") stringResource(R.string.player_quality_data_saver) else it },
                        // Check marks the PICK under manual (v97 label
                        // fix): actual-variant check moved the tick
                        // to 480 under a manual 720 pick. Footer
                        // still names the actual height. Pending
                        // pick wins; Auto row owns the Auto check.
                        selected = if (state.pendingQualityBand != null) {
                            rung.band.equals(state.pendingQualityBand, ignoreCase = true)
                        } else !state.qualityAuto &&
                            com.raddstream.app.data.QualityCategory
                                .sameCategory(rung.band, state.qualityBand),
                        onClick = { vm.selectQualityBand(rung.band) },
                    )
                }
                // Team B: manual 480/720/1080 always visible. A band
                // with no real rung stays as a disabled honest row
                // (Stranger S1E1 showed no manual options at all);
                // available bands already rendered as rung rows above.
                AutoLabelTruth.manualOptions(
                    state.qualitySheetRows.map { it.first.band },
                ).filter { !it.available }.forEach { option ->
                    QualityRow(
                        title = if (bandLocked(option.label)) "${option.label} \u265b" else option.label,
                        sizeText = if (bandLocked(option.label)) "Premium" else stringResource(R.string.detail_sheet_no_working_link),
                        badgeText = if (bandLocked(option.label)) "Premium" else null,
                        selected = option.label.equals(
                            state.pendingQualityBand, ignoreCase = true,
                        ),
                        // APK4503 Naruto 480: a disabled row ate the
                        // tap with no toast. Keep it tappable so the
                        // VM explains / steps to the highest lower.
                        enabled = true,
                        onClick = { vm.selectQualityBand(option.label) },
                    )
                }
            }
            val dataSaverLabel = stringResource(R.string.player_data_saver)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        dataSaverLabel,
                        color = Color.White,
                        fontSize = brandSp(14),
                    )
                    // 3864: name the ACTUAL band. A manual pick is never
                    // silently capped; if the playing variant differs,
                    // say so. Auto capped start says its real start.
                    Text(
                        when (saveDataFooter(state.qualityAuto, state.dataSaver, state.dataSaverCappedStart, state.onWifi)) {
                            SaveDataFooter.MANUAL ->
                                if (state.playingVideoHeight != null && state.playingVideoHeight > 0) {
                                    stringResource(R.string.player_playing_band, state.playingVideoHeight) +
                                        stringResource(R.string.player_data_saver_manual_suffix)
                                } else {
                                    stringResource(R.string.player_data_saver_manual)
                                }
                            SaveDataFooter.CAPPED_AUTO ->
                                stringResource(R.string.player_auto_starts_at, state.qualityBand ?: "480p")
                            SaveDataFooter.ON_WIFI ->
                                stringResource(R.string.player_data_saver_on_wifi)
                            SaveDataFooter.ON_MOBILE ->
                                stringResource(R.string.player_data_saver_on)
                            SaveDataFooter.OFF ->
                                stringResource(R.string.player_off_label)
                        },
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = brandSp(12),
                    )
                }
                Switch(
                    modifier = Modifier.semantics {
                        contentDescription = dataSaverLabel
                    },
                    checked = state.dataSaver,
                    onCheckedChange = { vm.setDataSaver(it) },
                    thumbContent = if (state.dataSaver) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }
        }
    }
}

/**
 * APK4503 Save Data truth: DATA_SAVER only when Save Data actually
 * capped this Auto start (on, mobile data, capped). A manual 480p
 * pick, Wi-Fi, or Save Data off never wears the badge. Pure.
 */
internal fun playerQualityBadge(
    isAuto: Boolean,
    bandLabel: String,
    dataSaver: Boolean = false,
    cappedStart: Boolean = false,
    onWifi: Boolean = false,
): String? = when {
    isAuto && dataSaver && cappedStart && !onWifi -> "DATA_SAVER"
    isAuto -> "RECOMMENDED"
    dataSaver && cappedStart && !onWifi &&
        (bandLabel.contains("480") || bandLabel.contains("360")) -> "DATA_SAVER"
    else -> null
}

/** Footer kind so words and badge can never contradict. Pure. */
internal enum class SaveDataFooter { MANUAL, CAPPED_AUTO, ON_WIFI, ON_MOBILE, OFF }

internal fun saveDataFooter(
    qualityAuto: Boolean,
    dataSaver: Boolean,
    cappedStart: Boolean,
    onWifi: Boolean,
): SaveDataFooter = when {
    !qualityAuto -> SaveDataFooter.MANUAL
    dataSaver && cappedStart && !onWifi -> SaveDataFooter.CAPPED_AUTO
    dataSaver && onWifi -> SaveDataFooter.ON_WIFI
    dataSaver -> SaveDataFooter.ON_MOBILE
    else -> SaveDataFooter.OFF
}

/**
 * Player quality row = Detail quality card (24 Dec spec): 62dp,
 * 16dp radius, selected jade border + tint, radio dot, badge, honest
 * size slot on the right. Jade is MxBlue (#2BC79A); no red, no host words.
 */
@Composable
private fun QualityRow(
    title: String,
    sizeText: String?,
    selected: Boolean,
    onClick: () -> Unit,
    badgeText: String? = null,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = RaddTokens.Space.Md, vertical = RaddTokens.Space.Xxs)
            .clip(RaddTokens.Shape.Group)
            .background(
                if (selected) MxBlue.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
            )
            .border(
                width = if (selected) {
                    RaddTokens.Border.Selected
                } else {
                    RaddTokens.Border.Hairline
                },
                color = if (selected) MxBlue else Color.White.copy(alpha = 0.14f),
                shape = RaddTokens.Shape.Group,
            )
            .then(if (enabled) Modifier.clickableNoRipple(onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(title, badgeText, sizeText)
                    .joinToString(", ")
                this.selected = selected
                if (!enabled) disabled()
            }
            .heightIn(min = RaddTokens.Component.DetailQualityCardMinHeight)
            .padding(
                horizontal = RaddTokens.Component.DetailQualityRowPaddingHorizontal,
                vertical = RaddTokens.Space.Sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(RaddTokens.Icon.Lg)
                .border(
                    width = RaddTokens.Border.Emphasis,
                    color = if (selected) MxBlue else Color.White.copy(alpha = 0.55f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(RaddTokens.Space.Sm)
                        .background(MxBlue, CircleShape),
                )
            }
        }
        Spacer(Modifier.width(RaddTokens.Space.Md))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = if (enabled) Color.White else Color.White.copy(alpha = 0.45f),
                    fontSize = brandSp(14),
                    fontWeight = FontWeight.SemiBold,
                    // Critical label wraps, never ellipsises.
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                badgeText?.let { badge ->
                    Spacer(Modifier.width(RaddTokens.Space.Sm))
                    Surface(shape = RaddTokens.Shape.Pill, color = MxBlue) {
                        Text(
                            text = badge,
                            color = Color.Black,
                            fontSize = brandSp(11),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(
                                horizontal = RaddTokens.Space.Sm,
                                vertical = RaddTokens.Component.DetailQualityBadgePaddingVertical,
                            ),
                        )
                    }
                }
            }
            sizeText?.let {
                Text(
                    it,
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = brandSp(12),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_action_check),
                contentDescription = null,
                tint = MxBlue,
                modifier = Modifier.size(RaddTokens.Icon.Lg),
            )
        }
    }
}

/**
 * One source in the Switch source sheet (Stitch popups mockup): the
 * quality label, the file's real size when the bundle knows it, a small
 * grey "Playing" pill on the print that is playing now, and the jade
 * check — the same selected-row language as [QualityRow], with the pill
 * the mockup draws instead of a plain "Playing" suffix. No size is ever
 * invented: sizeBytes 0 means the bundle never measured it, so the row
 * shows the label alone. Internal, like the other mockup surfaces, so
 * the row can be composed in a test.
 */
@Composable
internal fun SwitchSourceRow(title: String, sizeText: String?, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickableNoRipple(onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = listOfNotNull(title, sizeText).joinToString(", ")
                this.selected = playing
            }
            .heightIn(min = MinControlTarget)
            .background(
                if (playing) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                MaterialTheme.shapes.small,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = if (playing) MxBlue else Color.White,
            fontSize = brandSp(14),
            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (sizeText != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                sizeText,
                color = Color.White.copy(alpha = 0.5f),
                fontSize = brandSp(12),
                maxLines = 2,
            )
        }
        if (playing) {
            Spacer(Modifier.width(8.dp))
            Surface(
                color = Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    stringResource(R.string.player_playing),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = brandSp(11),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        // 3834 Lane C: the Playing pill is the one Now-Playing mark;
        // the extra check beside it duplicated the same signal and
        // squeezed the title in the narrow landscape panel.
    }
}

/**
 * The sleep-timer sheet (Stitch popups mockup): a bottom sheet with a
 * drag handle, a title with an X, and the rows in the mockup's order —
 * Off first (checked while the timer is off), then 15/30/45/60 minutes,
 * then End of episode. A running countdown marks its own preset: the
 * smallest offered preset the remaining time still fits in, so the check
 * follows the timer instead of freezing at the pick. The fading line and
 * the fade note stay; the behaviour is untouched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepSheet(state: PlayerUiState, vm: PlayerViewModel) {
    PlayerSheet(onDismiss = { vm.hideSleepSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(stringResource(R.string.player_sleep_timer), onDismiss = { vm.hideSleepSheet() })
            if (state.sleep.mode == SleepMode.COUNTDOWN) {
                Text(
                    stringResource(R.string.player_sleep_fading, state.sleep.remainingMs.formatTime()),
                    color = MxBlue,
                    fontSize = brandSp(14),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            // The preset the countdown is running from: remaining time only
            // ever falls, so it is the smallest offered preset it still
            // fits in. Zero remaining means the timer fired — no preset.
            val runningPreset = if (state.sleep.mode == SleepMode.COUNTDOWN && state.sleep.remainingMs > 0) {
                SleepTimerState.SHEET_PRESETS_MS.filter { it >= state.sleep.remainingMs }.minOrNull()
            } else {
                null
            }
            SheetRow(
                label = stringResource(R.string.player_off_label),
                selected = state.sleep.mode == SleepMode.OFF,
                // PL-2: a pick closes the sheet, like Quality/More.
            ) { vm.cancelSleep(); vm.hideSleepSheet() }
            // Spacious pass: the four presets as ONE 48dp segmented row
            // (15/30/45/60) instead of four stacked rows — the check
            // follows the running countdown, as before.
            SheetSegmentedRow(
                cells = SleepTimerState.SHEET_PRESETS_MS.map { preset ->
                    SheetSegmentedCell(
                        label = stringResource(R.string.player_sleep_preset_minutes, preset / 60_000),
                        selected = preset == runningPreset,
                    ) { vm.startSleepCountdown(preset); vm.hideSleepSheet() }
                },
            )
            SheetRow(
                label = stringResource(R.string.player_sleep_at_end),
                selected = state.sleep.mode == SleepMode.END_OF_VIDEO,
            ) { vm.sleepAtVideoEnd(); vm.hideSleepSheet() }
            Text(
                stringResource(R.string.player_sleep_note),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = brandSp(12),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Speed preset check: while the slider is held the grid checks
 * the snapped target the release will apply; at rest it checks
 * only an exact match, so a legacy/restored 1.25x checks nothing
 * instead of claiming 1x. Pure.
 */
internal fun speedPresetSelected(shownSpeed: Float, dragging: Boolean, preset: Float): Boolean =
    if (dragging) GestureMapper.snapSpeed(shownSpeed) == preset else shownSpeed == preset

/**
 * Subtitle-size slider value as the percent actually applied:
 * nearest whole percent inside the offered 50–200 range. The old
 * toInt() truncation made a downward drag jump a whole percent
 * the moment the thumb left the integer (100 -> 99.9 read 99)
 * while an upward drag lagged one behind the thumb. Pure.
 */
internal fun subtitleSizePercent(sliderValue: Float): Int =
    if (sliderValue.isFinite()) sliderValue.roundToInt().coerceIn(50, 200) else 100

/**
 * Subtitle-position label percent: nearest whole percent of the
 * 0–40% travel. Truncation read 8% for a 8.9% seat, so the
 * label always lagged the thumb by up to a percent. Pure.
 */
internal fun subtitlePositionPercent(bottomFraction: Float): Int =
    if (bottomFraction.isFinite()) {
        (bottomFraction.coerceIn(0f, 0.4f) * 100f).roundToInt()
    } else {
        0
    }

/**
 * Spacious pass — the button equivalent of a slider, merged with its
 * label into ONE 48dp row: the label left, the value centre, a − button
 * and a + button (48dp each) right. The slider sits directly below with
 * no gap, so label + stepper + slider read as one control. A tap moves
 * exactly one step, for the viewer who cannot or will not drag. The
 * value label is the slider's own label, so the two never disagree.
 */
@Composable
private fun StepperHeaderRow(
    label: String,
    valueLabel: String,
    onDown: () -> Unit,
    onUp: () -> Unit,
    downDescription: String,
    upDescription: String,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = MinControlTarget)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = brandSp(14),
            // Narrow landscape panel: wrap to two lines instead of
            // truncating "Subtitle position" to "Subtitle pos…".
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            valueLabel,
            color = Color.White,
            fontSize = brandSp(14),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onDown, modifier = Modifier.size(MinControlTarget)) {
            Icon(painter = painterResource(R.drawable.ic_action_remove), contentDescription = downDescription, tint = Color.White)
        }
        IconButton(onClick = onUp, modifier = Modifier.size(MinControlTarget)) {
            Icon(painter = painterResource(R.drawable.ic_action_add), contentDescription = upDescription, tint = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubtitleSettingsSheet(state: PlayerUiState, vm: PlayerViewModel) {
    val ctx = LocalContext.current
    val externalSubtitleFallback = stringResource(R.string.player_external_subtitle)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = queryDisplayName(ctx, uri) ?: externalSubtitleFallback
            val hint = name.substringAfterLast('.', "srt").lowercase()
            vm.addExternalSubtitle(url = uri.toString(), label = name, formatHint = hint)
        }
    }
    PlayerSheet(onDismiss = { vm.hideSubtitleSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(stringResource(R.string.player_subtitles_title), onDismiss = { vm.hideSubtitleSheet() })
            // Subtitles only: audio tracks live behind the separate
            // music icon (TracksSheet). Mixing both here duplicated
            // that sheet and made Off read as a sound choice.
            // 3941 flaw 4: ONE order, driven by CcSheetPolicy —
            // Off, tracks / proven-none / checking, Add from device,
            // Search online, Sync. No dead row, no duplicate Add/
            // Online/Sync at the bottom (the old sheet had all three
            // twice, and the top Online row did nothing on tap).
            val hasTrack = state.subtitleTracks.isNotEmpty() ||
                state.bundleSubtitleTracks.isNotEmpty() ||
                state.customSubtitleLoaded != null || state.nativeExternals.isNotEmpty()
            val playingBand = state.autoQualityBand ?: state.qualityBand
            val ccPlan = com.raddstream.app.player.CcSheetPolicy.plan(
                tracksKnown = state.tracksKnown,
                subtitleTrackCount = state.subtitleTracks.size,
                bundleTrackCount = state.bundleSubtitleTracks.size,
                customLoaded = state.customSubtitleLoaded != null,
                nativeExternalCount = state.nativeExternals.size,
                // APK4625 lane D: Off is checked from the ACTUAL
                // selection (checkedSubtitleId), never intent — an
                // English intent Media3 never selected reads Off,
                // honestly. A bundle overlay pick still counts.
                selectedSubtitleId = if (state.pendingSubtitleOff) {
                    null
                } else {
                    checkedSubtitleId(state)
                        ?: state.bundleSubtitleTracks
                            .firstOrNull { it.id == state.selectedSubtitleId }?.id
                },
                // APK4643 same-copy: the rung of the copy actually
                // playing (active handle first), never another
                // same-band copy's claim.
                subtitleTruth = state.qualityRungs
                    .firstOrNull {
                        it.streamId == state.activeRendition?.playback?.streamId &&
                            it.band == playingBand
                    }?.subtitleTruth
                    ?: state.qualityRungs
                        .firstOrNull {
                            it.streamId == state.activeRendition?.playback?.streamId
                        }?.subtitleTruth
                    ?: state.qualityRungs
                        .firstOrNull { it.band == playingBand }?.subtitleTruth
                    ?: state.qualityRungs.singleOrNull()?.subtitleTruth,
                checkingExpired = state.startElapsedMs >= 30_000L &&
                    !state.isPlaying && state.positionMs <= 0L,
            )
            val subtitleOn = subtitleAppearanceVisible(
                checkedTrackId = if (state.pendingSubtitleOff) {
                    null
                } else {
                    checkedSubtitleId(state)
                },
                selectedBundleId = if (state.pendingSubtitleOff) {
                    null
                } else {
                    state.bundleSubtitleTracks
                        .firstOrNull { it.id == state.selectedSubtitleId }?.id
                },
                customLoaded = !state.pendingSubtitleOff &&
                    state.customSubtitleLoaded != null,
                nativeExternalCount = if (state.pendingSubtitleOff) {
                    0
                } else {
                    state.nativeExternals.size
                },
            )
            // SAF/custom checked row (bundle rows check themselves
            // in TRACKS): a loaded file is a visible selection.
            if (state.customSubtitleLoaded != null &&
                state.bundleSubtitleTracks.none { it.id == state.selectedSubtitleId }
            ) {
                SubtitlePillRow(
                    label = state.customSubtitleLoaded ?: "",
                    selected = state.pendingSubtitleId == null &&
                        !state.pendingSubtitleOff,
                ) {
                    vm.hideSubtitleSheet()
                }
            }
            if (state.customSubtitleLoaded == null) {
                state.nativeExternals.forEach { ext ->
                    SubtitlePillRow(
                        label = ext.label,
                        selected = checkedSubtitleId(state) != null,
                    ) { vm.hideSubtitleSheet() }
                }
            }
            visibleCcRows(ccPlan.rows).forEach { row ->
                when (row) {
                    com.raddstream.app.player.CcSheetPolicy.Row.OFF -> {
                        // One heading only: SheetTitle above.
                        SubtitlePillRow(
                            label = stringResource(R.string.player_off_label),
                            selected = state.pendingSubtitleOff || ccPlan.offSelected,
                        ) {
                            vm.selectSubtitleTrack(null, announce = true); vm.hideSubtitleSheet()
                        }
                    }
                    com.raddstream.app.player.CcSheetPolicy.Row.TRACKS -> {
                        val dedupedSubtitles = com.raddstream.app.player.orderSubtitleRows(
                            dedupeTrackRows(
                                state.subtitleTracks, { com.raddstream.app.player.trackDedupeKey(it) },
                                { it.id == checkedSubtitleId(state) }, { it.supported },
                            ),
                            { it.language },
                            { AudioTrackMatcher.displayAudioName(it.language, it.label) ?: it.label },
                        )
                        dedupedSubtitles.forEach { track ->
                            // PL-15: same clean name as the audio rows — a subtitle
                            // track stamped "MoviezGuru.vip" reads "English" when it
                            // declares one, "Subtitle N" when it declares none.
                            // PL-2 + PL-4: a pick both announces itself and closes
                            // the sheet. 3872: checked = actual Media3 track.
                            // 3582: a text track Media3 flags supported=false
                            // still renders on a manual pick (the VM door and
                            // SubtitleTrackPolicy both allow text), so the
                            // sheet must not disable it or label it
                            // unsupported — that blocked the English default
                            // exactly when the flag lied. Audio rows keep
                            // the supported gate above.
                            SubtitlePillRow(
                                label = track.label,
                                selected = !state.pendingSubtitleOff &&
                                    track.id == checkedSubtitleId(state),
                                enabled = true,
                            ) {
                                vm.selectSubtitleTrack(track, announce = true); vm.hideSubtitleSheet()
                            }
                        }
                        // G7: the bundle's overlay languages (SRT/VTT/ASS) — Media3
                        // cannot list them, because they ride our overlay instead of
                        // the MediaItem. A pick swaps the overlay file; playback never
                        // restarts and the position never moves.
                        // 3694: one row per language across native + bundle.
                        com.raddstream.app.player.bundleOptionsNotInNative(
                            state.bundleSubtitleTracks,
                            dedupedSubtitles.map { it.language },
                        ).let { rows ->
                            // Keep a selected bundle row even if deduped away.
                            val selected = state.bundleSubtitleTracks
                                .firstOrNull { it.id == state.selectedSubtitleId }
                            val kept = if (selected != null && rows.none { it.id == selected.id }) rows + selected else rows
                            com.raddstream.app.player.orderSubtitleRows(
                                kept, { it.language },
                                { AudioTrackMatcher.displayAudioName(it.language, it.label) ?: it.label },
                            )
                        }
                            .forEach { track ->
                            SubtitlePillRow(
                                label = track.label,
                                selected = track.id == state.pendingSubtitleId ||
                                    (state.pendingSubtitleId == null &&
                                        !state.pendingSubtitleOff &&
                                        track.id == state.selectedSubtitleId),
                            ) {
                                vm.selectBundleSubtitle(track, announce = true); vm.hideSubtitleSheet()
                            }
                        }
                    }
                    // Filtered out by visibleCcRows: Off is the one none-state.
                    com.raddstream.app.player.CcSheetPolicy.Row.NO_SUBTITLES -> Unit
                    com.raddstream.app.player.CcSheetPolicy.Row.CHECKING ->
                        if (!tracksTerminal(state)) {
                            Text(
                                stringResource(R.string.player_tracks_checking),
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = brandSp(12),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    com.raddstream.app.player.CcSheetPolicy.Row.ADD_FROM_DEVICE ->
                        SheetRow(label = stringResource(R.string.player_subtitle_load)) {
                            runCatching { picker.launch(arrayOf("*/*")) }
                        }
                    // Filtered out by visibleCcRows until a real source exists.
                    com.raddstream.app.player.CcSheetPolicy.Row.SEARCH_ONLINE -> Unit
                    com.raddstream.app.player.CcSheetPolicy.Row.SYNC_OFFSET -> {
                        // Timing belongs to a subtitle that is on; sound
                        // timing lives in the Sound sheet, not here.
                        if (subtitleOn) SheetRow(label = stringResource(R.string.player_subtitle_sync, SubtitleOffset.format(state.subtitle.delayMs))) {
                            vm.showSubtitleOffsetSheet()
                        }
                        if (subtitleOn && !hasTrack) {
                            Text(
                                stringResource(R.string.player_subtitle_sync_always_note),
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = brandSp(11),
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
            // Appearance only while subtitles are on — styling text
            // that is not showing is dead chrome under Off/None.
            if (subtitleOn) {
            Spacer(Modifier.height(8.dp))
            SheetSection(stringResource(R.string.player_sheet_section_appearance))
            // Live style proof: the preview wears the exact colour/size/
            // weight/background the cue will wear.
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.player_subtitle_preview),
                    color = state.subtitle.colour.paint(),
                    fontSize = brandSp(16f * state.subtitle.sizePercent / 100f),
                    fontWeight = if (state.subtitle.bold) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = when (state.subtitle.font.name) {
                        "SERIF" -> FontFamily.Serif
                        "MONOSPACE" -> FontFamily.Monospace
                        else -> FontFamily.Default
                    },
                    modifier = if (state.subtitle.textBackground) {
                        Modifier.background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    } else Modifier,
                )
            }
            // Spacious pass: label + stepper in one 48dp row, slider
            // directly below with no gap — one control, not three.
            StepperHeaderRow(
                label = stringResource(R.string.player_subtitle_size_label),
                valueLabel = stringResource(R.string.player_percent, state.subtitle.sizePercent),
                onDown = { vm.setSubtitleSettings(state.subtitle.copy(sizePercent = (state.subtitle.sizePercent - 10).coerceIn(50, 200))) },
                onUp = { vm.setSubtitleSettings(state.subtitle.copy(sizePercent = (state.subtitle.sizePercent + 10).coerceIn(50, 200))) },
                downDescription = stringResource(R.string.player_subtitle_size_down),
                upDescription = stringResource(R.string.player_subtitle_size_up),
            )
            Slider(
                value = state.subtitle.sizePercent.toFloat(),
                onValueChange = { vm.setSubtitleSettings(state.subtitle.copy(sizePercent = subtitleSizePercent(it))) },
                valueRange = 50f..200f,
                colors = SliderDefaults.colors(
                    thumbColor = MxBlue,
                    activeTrackColor = MxBlue,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                ),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            StepperHeaderRow(
                label = stringResource(R.string.player_subtitle_position_label),
                valueLabel = stringResource(R.string.player_percent, subtitlePositionPercent(state.subtitle.bottomFraction)),
                onDown = { vm.setSubtitleSettings(state.subtitle.copy(bottomFraction = (state.subtitle.bottomFraction - 0.05f).coerceIn(0f, 0.4f))) },
                onUp = { vm.setSubtitleSettings(state.subtitle.copy(bottomFraction = (state.subtitle.bottomFraction + 0.05f).coerceIn(0f, 0.4f))) },
                downDescription = stringResource(R.string.player_subtitle_position_down),
                upDescription = stringResource(R.string.player_subtitle_position_up),
            )
            Slider(
                value = state.subtitle.bottomFraction,
                onValueChange = { vm.setSubtitleSettings(state.subtitle.copy(bottomFraction = it)) },
                valueRange = 0f..0.4f,
                colors = SliderDefaults.colors(
                    thumbColor = MxBlue,
                    activeTrackColor = MxBlue,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                ),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            val switchHaptics = LocalHapticFeedback.current
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                val boldLabel = stringResource(R.string.player_subtitle_bold)
                Text(boldLabel, color = Color.White, fontSize = brandSp(14), modifier = Modifier.weight(1f))
                Switch(
                    modifier = Modifier.semantics { contentDescription = boldLabel },
                    checked = state.subtitle.bold,
                    onCheckedChange = {
                        switchHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.setSubtitleSettings(state.subtitle.copy(bold = it))
                    },
                    thumbContent = if (state.subtitle.bold) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                val bgLabel = stringResource(R.string.player_subtitle_background)
                Text(bgLabel, color = Color.White, fontSize = brandSp(14), modifier = Modifier.weight(1f))
                Switch(
                    modifier = Modifier.semantics { contentDescription = bgLabel },
                    checked = state.subtitle.textBackground,
                    onCheckedChange = {
                        switchHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.setSubtitleSettings(state.subtitle.copy(textBackground = it))
                    },
                    thumbContent = if (state.subtitle.textBackground) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }

            Text(
                stringResource(R.string.player_subtitle_colour),
                color = Color.White,
                fontSize = brandSp(14),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SubtitleColor.entries.forEach { colour ->
                    SubtitleColourSwatch(
                        colour = colour,
                        selected = colour == state.subtitle.colour,
                        onSelect = { vm.setSubtitleSettings(state.subtitle.copy(colour = colour)) },
                    )
                }
            }

            Text(
                stringResource(R.string.player_subtitle_font),
                color = Color.White,
                fontSize = brandSp(14),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            // Spacious pass: the three fonts as ONE 48dp segmented row.
            SheetSegmentedRow(
                cells = SubtitleFont.entries.map { font ->
                    SheetSegmentedCell(
                        label = font.label,
                        selected = font == state.subtitle.font,
                    ) { vm.setSubtitleSettings(state.subtitle.copy(font = font)) }
                },
            )

            Text(
                stringResource(R.string.player_subtitle_edge),
                color = Color.White,
                fontSize = brandSp(14),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            // Spacious pass: the three edges as ONE 48dp segmented row.
            SheetSegmentedRow(
                cells = SubtitleEdge.entries.map { edge ->
                    SheetSegmentedCell(
                        label = edge.label,
                        selected = edge == state.subtitle.edge,
                    ) { vm.setSubtitleSettings(state.subtitle.copy(edge = edge)) }
                },
            )

            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                val embeddedLabel = stringResource(R.string.player_subtitle_embedded_styles)
                Text(embeddedLabel, color = Color.White, fontSize = brandSp(14), modifier = Modifier.weight(1f))
                Switch(
                    modifier = Modifier.semantics { contentDescription = embeddedLabel },
                    checked = state.subtitle.useEmbeddedStyles,
                    onCheckedChange = {
                        switchHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.setSubtitleSettings(state.subtitle.copy(useEmbeddedStyles = it))
                    },
                    thumbContent = if (state.subtitle.useEmbeddedStyles) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }
            Text(
                stringResource(R.string.player_subtitle_embedded_styles_note),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = brandSp(11),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                stringResource(R.string.player_subtitle_gesture_hint),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = brandSp(11),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            }
            Spacer(Modifier.height(8.dp))
            if (state.customSubtitleLoaded != null) {
                SheetRow(label = stringResource(R.string.player_subtitle_remove, state.customSubtitleLoaded ?: "")) { vm.removeCustomSubtitle() }
                Text(
                    stringResource(R.string.player_subtitle_sync_note),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = brandSp(11),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TracksSheet(state: PlayerUiState, vm: PlayerViewModel) {
    PlayerSheet(onDismiss = { vm.hideTracksSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(stringResource(R.string.player_audio_title), onDismiss = { vm.hideTracksSheet() })
            if (state.audioTracks.isEmpty()) {
                Text(
                    when (trackInventoryUi(
                        state.tracksKnown, 0, tracksTerminal(state),
                    )) {
                        TrackInventoryUi.CHECKING ->
                            stringResource(R.string.player_tracks_checking)
                        TrackInventoryUi.UNAVAILABLE ->
                            if (tracksTerminal(state)) stringResource(R.string.player_audio_tracks_unavailable)
                            else stringResource(R.string.player_audio_none)
                        TrackInventoryUi.AVAILABLE ->
                            stringResource(R.string.player_audio_none)
                    },
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = brandSp(12),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            // Preferred language first, fallback second; the ordinal
            // still names the track in muxer order ("Sound N").
            val audioRows = orderAudioRowsPreferredFirst(
                dedupeTrackRows(state.audioTracks, { com.raddstream.app.player.trackDedupeKey(it) }, { it.id == checkedAudioId(state) }, { it.supported })
                    .withIndex().toList(),
                preferredLanguage = state.preferredAudioLanguage,
                fallbackLanguage = state.preferredAudioFallback,
                languageOf = { it.value.language },
                labelOf = { it.value.label },
            )
            audioRows.forEach { (index, track) ->
                SheetRow(
                    // PL-15: see the Subtitles sheet — one clean name, one
                    // checkmark source. PL-2: a pick closes the sheet.
                    label = trackRowLabel(
                        track, index + 1, state.audioTracks.size,
                        state.serverAudioLanguages,
                    ),
                    selected = track.id == checkedAudioId(state),
                    enabled = track.supported,
                ) { vm.selectAudioTrack(track, announce = true); vm.hideTracksSheet() }
            }
            if (state.canCycleAudio) {
                SheetRow(label = stringResource(R.string.player_cycle_audio)) {
                    vm.cycleAudioTrack(); vm.hideTracksSheet()
                }
            }
            if (state.audioTracks.isNotEmpty()) {
                // The preferred-audio note names the preference only when it
                // names a real language: a stored preference of "und" or
                // "Unknown" is a missing value, not a language, so the line
                // is hidden instead of reading "Preferred audio: und".
                val preferredAudioName = state.preferredAudioLanguage?.let {
                    AudioTrackPolicy.nameFor(it) ?: AudioTrackMatcher.displayableLanguageTag(it)
                }
                if (preferredAudioName != null) {
                    Text(
                        stringResource(
                            R.string.player_preferred_audio,
                            preferredAudioName,
                        ),
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = brandSp(11),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // Spacious pass: Stereo + Audio-only as ONE 48dp row with two
            // toggle cells (label + Switch each) instead of two stacked
            // rows — both stay one tap away, side by side.
            SheetTogglePair(
                leftLabel = stringResource(R.string.player_stereo_only_toggle),
                leftChecked = state.stereoOnly,
                onLeftChange = { vm.toggleStereoOnly() },
                rightLabel = stringResource(R.string.player_audio_only_toggle),
                rightChecked = state.audioOnly,
                onRightChange = { vm.toggleAudioOnly() },
            )
            Text(
                stringResource(R.string.player_stereo_note),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = brandSp(11),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            // Sound timing + EQ live with the sound they change —
            // out of the subtitle sheet and out of More.
            SheetRow(label = stringResource(R.string.player_sound_timing, AudioOffset.format(state.audioDelayMs))) {
                vm.hideTracksSheet()
                vm.showSubtitleOffsetSheet()
            }
            SheetRow(
                label = stringResource(
                    R.string.player_equalizer_with_preset,
                    eqPresetLabel(state.eqState.presetId),
                ),
            ) {
                vm.hideTracksSheet()
                vm.showEqSheet()
            }
        }
    }
}

/**
 * P1-9 unified external-player gate: the row, this check and the
 * handler must agree. The handler hands over playUrl, so a
 * streamId alone is not enough (that mismatch was a silent
 * no-op tap); a local file has neither; and a rendition that
 * needs http headers/cookies cannot play in another app (the
 * intent cannot carry them), so it is refused here with a
 * toast instead of failing silently over there. Pure, so the
 * sheet and the tests read the same rule. Share was removed
 * 23 Dec 2026 by owner order and does not return.
 */
internal fun canOpenExternalPlayer(state: PlayerUiState): Boolean {
    val playback = state.activeRendition?.playback ?: return false
    val streamId = playback.streamId?.trim()
    val playUrl = playback.playUrl?.trim()
    return !streamId.isNullOrBlank() && streamId != "local" &&
        !playUrl.isNullOrBlank() &&
        (playUrl.startsWith("https://") || playUrl.startsWith("http://")) &&
        playback.httpHeaders.isEmpty()
}

/**
 * The More sheet (plan §4.3): every control that is not one of the six primaries,
 * grouped exactly like MX's overflow — Playback / Subtitle / Audio / Tools. Nothing
 * was deleted in step 3, only moved here from the bottom row; every row below calls
 * the same ViewModel function its button used to call. A row that opens another
 * sheet or dialog hides More first (the PrintLogSheet pattern), so two sheets never
 * stack; a row that acts directly closes More too, so the viewer sees the picture,
 * not the menu, after the tap. Lock and Quality are secondary rows here too:
 * top/edge seats can be hidden (horizontal pane, chrome faded), so More is
 * the always-reachable overflow for both. EQ stays in Sound only.
 * The 0–200% audio boost lives in Settings → Audio now (P1-15, audit B-18),
 * not in the player at all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoreSheet(
    state: PlayerUiState,
    vm: PlayerViewModel,
    // Landscape "Exit fullscreen" collapses to portrait at the
    // same position (PlayerScreenContent owns the shape); the
    // default bars-only toggle is only a fallback for callers
    // with no shape to collapse.
    onExitFullscreen: () -> Unit = { vm.toggleFullscreen() },
) {
    val moreContext = LocalContext.current
    val externalRefusal = stringResource(R.string.detail_sheet_no_working_link)
    PlayerSheet(onDismiss = { vm.hideMoreSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(stringResource(R.string.player_more), onDismiss = { vm.hideMoreSheet() })
            SheetSection(stringResource(R.string.player_more_playback))
            if (!state.isLive) SheetRow(label = stringResource(R.string.player_speed_label, state.speed)) {
                vm.hideMoreSheet()
                vm.showSpeedSheet()
            }
            SheetRow(
                label = state.qualityChoiceLabel?.takeIf { it.isNotBlank() }?.let {
                    stringResource(R.string.player_quality_label, it)
                } ?: stringResource(R.string.player_quality_title),
            ) {
                vm.hideMoreSheet()
                vm.showQualitySheet()
            }
            // 3926: Download the copy playing, from the player itself.
            if (!state.isLive) SheetRow(label = stringResource(R.string.player_download)) {
                vm.hideMoreSheet()
                vm.downloadCurrentCopy()
            }
            SheetRow(label = stringResource(R.string.player_sleep_timer)) {
                vm.hideMoreSheet()
                vm.showSleepSheet()
            }
            // Spacious pass: frame-step back/forward as ONE 48dp row —
            // two half-width cells — instead of two stacked rows.
            SheetTwoCells(
                leftLabel = stringResource(R.string.player_frame_back),
                onLeft = {
                    vm.hideMoreSheet()
                    vm.stepFrame(-1)
                },
                rightLabel = stringResource(R.string.player_frame_forward),
                onRight = {
                    vm.hideMoreSheet()
                    vm.stepFrame(1)
                },
            )
            // A-B repeat (§5 P14): set the two points of the loop. The sheet stays
            // open for both taps — setting A then B is one visit, not two — and the
            // row labels show the points once they are set, so the segment is visible.
            // Spacious pass: Set A / Set B / Clear as ONE 48dp row — A-time
            // and B-time as half-width cells, Clear as an icon-only X.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .heightIn(min = MinControlTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SheetCell(
                    label = state.abRepeat.aMs?.let {
                        stringResource(R.string.player_ab_point, "A", it.formatTime())
                    } ?: stringResource(R.string.player_ab_set_a),
                    onClick = { vm.setAbPointA() },
                    modifier = Modifier.weight(1f),
                )
                SheetCell(
                    label = state.abRepeat.bMs?.let {
                        stringResource(R.string.player_ab_point, "B", it.formatTime())
                    } ?: stringResource(R.string.player_ab_set_b),
                    onClick = { vm.setAbPointB() },
                    modifier = Modifier.weight(1f),
                )
                val abClearEnabled = state.abRepeat.hasA || state.abRepeat.hasB
                IconButton(
                    onClick = { vm.clearAbRepeat() },
                    enabled = abClearEnabled,
                    modifier = Modifier.size(MinControlTarget),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_close),
                        contentDescription = stringResource(R.string.player_ab_clear),
                        tint = Color.White.copy(alpha = if (abClearEnabled) 0.7f else 0.35f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            // Spacious pass: ±10s as ONE 48dp row — two half-width cells.
            SheetTwoCells(
                leftLabel = stringResource(R.string.player_rewind_seconds, (state.seekStepMs / 1000).toInt()),
                onLeft = {
                    vm.hideMoreSheet()
                    vm.seekBy(-state.seekStepMs)
                },
                rightLabel = stringResource(R.string.player_forward_seconds, (state.seekStepMs / 1000).toInt()),
                onRight = {
                    vm.hideMoreSheet()
                    vm.seekBy(state.seekStepMs)
                },
            )
            SheetRow(label = stringResource(R.string.player_orientation_label, state.orientation.label)) {
                vm.hideMoreSheet()
                vm.toggleOrientation()
            }
            if (state.pureCinemaAllowed) {
                SheetRow(label = stringResource(R.string.player_cinema_mode)) {
                    vm.hideMoreSheet()
                    vm.toggleViewMode()
                }
            }
            // No Subtitle/Audio sections here: CC and music icons own
            // those sheets; sync/cycle/toggles/EQ live inside them.
            SheetSection(stringResource(R.string.player_more_tools))
            // PL-11: "Next episode" and "Calibrate" are series rows — a movie or
            // a local file has no next episode to play and nothing to calibrate.
            // Lane C2: unknown successor stays tappable (tap resolves/
            // skips); only known-false hides the row.
            val (moreSeason, moreEpisode) =
                com.raddstream.app.player.PlayerAuditPolicy.effectiveEpisodeContext(
                    bundleSeason = state.bundle?.target?.season ?: 0,
                    bundleEpisode = state.bundle?.target?.episode ?: 0,
                    uiSeason = state.currentSeason,
                    uiEpisode = state.currentEpisode,
                )
            if (com.raddstream.app.player.PlayerAuditPolicy.canShowNext(state.isLive, state.isSeriesScope, state.hasNextEpisode, moreSeason, moreEpisode)) {
                SheetRow(label = stringResource(R.string.player_next_episode)) {
                    vm.hideMoreSheet()
                    vm.requestNextEpisode()
                }
            }
            SheetRow(label = stringResource(R.string.player_play_from_row)) {
                vm.hideMoreSheet()
                vm.showPlayFromDialog()
            }
            if (state.isSeriesScope) {
                SheetRow(label = stringResource(R.string.player_calibrate_row)) {
                    vm.hideMoreSheet()
                    vm.openCalibration()
                }
            }
            SheetRow(label = stringResource(R.string.player_prints_title)) {
                vm.hideMoreSheet()
                vm.showPrintSheet()
            }
            if (state.giveUp != null || state.deadlineGiveUp || state.connectionError != null || state.isOffline) {
                SheetRow(label = stringResource(R.string.player_retry_row)) {
                    vm.hideMoreSheet()
                    vm.retryCurrentCandidates()
                }
            }
            // P1-9: tap always answers. Refused copies (local,
            // no playUrl, header/cookie host) toast instead of a
            // dead disabled row; accepted copies pause + bank
            // first (pauseForPipClose is the pause-and-bank door)
            // so the other app never plays over our audio.
            SheetRow(label = stringResource(R.string.player_open_external_row)) {
                if (canOpenExternalPlayer(state)) {
                    vm.hideMoreSheet()
                    vm.pauseForPipClose()
                    vm.openWithExternalPlayer()
                } else {
                    android.widget.Toast.makeText(
                        moreContext, externalRefusal,
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            // Visual overhaul (13 Dec 2026): lock + fullscreen left the
            // top bar (title squeeze) and live here as secondary rows.
            SheetRow(label = stringResource(R.string.player_lock)) {
                vm.hideMoreSheet()
                vm.setLocked(true)
            }
            SheetRow(
                label = stringResource(
                    if (state.fullscreen) R.string.player_exit_fullscreen
                    else R.string.player_fullscreen,
                ),
            ) {
                vm.hideMoreSheet()
                onExitFullscreen()
            }
            // P0-10 (road to 100/100, audit B-16): the decoder switch lives
            // here now — the top bar no longer carries HW/SW text. It shows
            // only after a playback error (giveUp / deadlineGiveUp /
            // connectionError): a decoder switch is a support tool, not
            // everyday chrome. The row names the switch target and the mode
            // the player is in now, so the viewer knows what a tap changes.
            if (state.giveUp != null || state.deadlineGiveUp || state.connectionError != null) {
                SheetSection(stringResource(R.string.player_playback_issue))
                SheetRow(
                    label = if (state.decoderMode == DecoderMode.HARDWARE) {
                        stringResource(R.string.player_decoder_switch_to_software) +
                            " · " + stringResource(R.string.player_decoder_hw)
                    } else {
                        stringResource(R.string.player_decoder_switch_to_hardware) +
                            " · " + stringResource(R.string.player_decoder_sw)
                    },
                ) {
                    vm.hideMoreSheet()
                    vm.toggleDecoderMode()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun PrintLogSheet(state: PlayerUiState, vm: PlayerViewModel) {
    // PL-6: the ranks, the failover log and the failover policy are debug, not
    // viewer-facing — they sit behind a long-press on the "Prints" title. The
    // sheet itself shows only quality, format and which print is playing.
    var debugVisible by remember { mutableStateOf(false) }
    PlayerSheet(onDismiss = { vm.hidePrintSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(
                stringResource(R.string.player_prints_title),
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = { debugVisible = !debugVisible },
                ),
                onDismiss = { vm.hidePrintSheet() },
            )
            // The start budget's proof (§5 P5): route-open → first-frame, measured on this
            // device. Absent until the first start lands — a switch mid-scene must not
            // overwrite it, so the ViewModel only records genuine starts.
            // Dev-cleanup (Nov 2026, F1): a start-timing stat is an owner diagnostic, not
            // viewer copy — it shows only behind the same long-press gate as the
            // failover log below.
            if (debugVisible) {
                state.lastFirstFrameMs?.let { firstFrameMs ->
                    val stats = com.raddstream.app.player
                        .firstFrameStats(state.firstFrameWindowMs)
                    Text(
                        stringResource(
                            R.string.player_first_frame,
                            StartDeadline.formatSeconds(firstFrameMs),
                        ) + if (stats != null && stats.count > 1) {
                            stringResource(
                                R.string.player_first_frame_stats,
                                StartDeadline.formatSeconds(stats.medianMs),
                                StartDeadline.formatSeconds(stats.p90Ms),
                                stats.count,
                            )
                        } else {
                            ""
                        },
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = brandSp(12),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            state.bundle?.renditions?.forEach { r ->
                val active = r.rank == state.activeRendition?.rank
                // PL-6: the row names the quality and the format, and marks the
                // print that is playing. The rank is debug — it shows only
                // behind the long-press above. Hate-audit H12/H17: the rows
                // are tappable now — the sheet is "Switch source", and a tap
                // loads that print at the current position; the HLS tag is
                // gone (jargon — the quality label is enough). The row is a
                // SwitchSourceRow (Stitch popups mockup): the file's real
                // size when the bundle knows it, a small grey "Playing" pill
                // on the print that is playing, and the jade check.
                val rowText = buildString {
                    append(r.viewerLabel())
                    if (debugVisible) append("  ·  #").append(r.rank)
                }
                SwitchSourceRow(
                    title = rowText,
                    sizeText = r.print.sizeBytes.takeIf { it > 0 }?.let { QualityOption.formatBytes(it) },
                    playing = active,
                    onClick = { vm.switchRendition(r) },
                )
            }
            // The note the header used to carry, as the mockup's footer:
            // switching keeps the viewer's place. It sits right under the
            // source rows, before the chapters and the debug sections.
            Text(
                stringResource(R.string.player_switch_keeps_place),
                color = Color.White.copy(alpha = 0.6f),
                fontSize = brandSp(12),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            // PL-6: the failover log and the policy are debug — a viewer needs to
            // know which print is playing, not the ladder it climbed. They show
            // only behind the long-press on the "Prints" title.
            if (debugVisible && state.failoverLog.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                SheetSection(stringResource(R.string.player_failover_log))
                state.failoverLog.forEach { record ->
                    Text(
                        stringResource(
                            R.string.player_failover_record,
                            record.rank,
                            record.label,
                            record.reason,
                            record.action,
                        ),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = brandSp(12),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            }
            // No Play-from / quality / calibrate / retry / external
            // rows here: More and the quality icon own those seats.
        }
    }
}

/**
 * A sheet's title row — the name on the left, and an X on the right
 * where the sheet takes one (speed, sleep, switch-source: the Stitch
 * sheets all carry it). Sheets without an X (subtitle, tracks, quality,
 * more) pass nothing and look exactly as before. The caller's modifier
 * (the switch-source sheet's long-press debug toggle) stays on the
 * title text, not the X.
 */
@Composable
private fun SheetTitle(text: String, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = brandSp(16),
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).then(modifier),
        )
        if (onDismiss != null) {
            IconButton(onClick = onDismiss, modifier = Modifier.size(MinControlTarget)) {
                Icon(
                    painterResource(R.drawable.ic_action_close),
                    stringResource(R.string.player_close),
                    tint = Color.White.copy(alpha = 0.7f),
                    // Spacious pass: the dismiss is a full 48dp target
                    // with a 24dp glyph — the old 32dp button was the
                    // sub-48dp target this pass fixes.
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/**
 * MX idea #8 — the equalizer sheet. One on/off row, the five named
 * presets, and five band sliders (−12..+12 dB, 1 dB steps). Every move
 * applies live through the ViewModel and is persisted, so the mix
 * survives the next episode and the next session. A slider move off a
 * preset becomes Custom; tapping a preset re-enables the EQ.
 *
 * Kids Lock: this sheet is only reachable from the More sheet, and the
 * whole chrome (More button included) is not composed while the player
 * is locked, so the EQ inherits the gate — there is no separate lock
 * check here.
 */
@Composable
internal fun EqSheet(state: PlayerUiState, vm: PlayerViewModel) {
    PlayerSheet(onDismiss = { vm.hideEqSheet() }) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp),
        ) {
            SheetTitle(stringResource(R.string.player_equalizer), onDismiss = { vm.hideEqSheet() })
            val switchHaptics = LocalHapticFeedback.current
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                val eqOnOffLabel = stringResource(
                    if (state.eqState.enabled) R.string.player_eq_on else R.string.player_eq_off,
                )
                Text(
                    eqOnOffLabel,
                    color = Color.White,
                    fontSize = brandSp(14),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    modifier = Modifier.semantics { contentDescription = eqOnOffLabel },
                    checked = state.eqState.enabled,
                    onCheckedChange = {
                        switchHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.setEqEnabled(it)
                    },
                    thumbContent = if (state.eqState.enabled) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }
            Spacer(Modifier.height(8.dp))
            SheetSection(stringResource(R.string.player_eq_presets_title))
            EqPresets.ALL.forEach { preset ->
                SheetRow(
                    label = eqPresetLabel(preset.id),
                    selected = state.eqState.presetId == preset.id,
                ) { vm.setEqPreset(preset.id) }
            }
            Spacer(Modifier.height(8.dp))
            SheetSection(stringResource(R.string.player_eq_bands_title))
            state.eqState.gainsDb.forEachIndexed { index, gain ->
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(eqBandLabelRes(index)),
                        color = Color.White,
                        fontSize = brandSp(14),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.player_eq_gain, gain.roundToInt()),
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = brandSp(12),
                    )
                }
                Slider(
                    value = gain,
                    onValueChange = { vm.setEqBandGain(index, it) },
                    valueRange = EQ_GAIN_MIN_DB..EQ_GAIN_MAX_DB,
                    // 24 dB of travel in 1 dB steps.
                    steps = 23,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

/** The preset's display name, by id; anything unrecognised reads Custom. */
@Composable
private fun eqPresetLabel(presetId: String): String = when (presetId) {
    EqPresets.FLAT.id -> stringResource(R.string.player_eq_preset_flat)
    EqPresets.NORMAL.id -> stringResource(R.string.player_eq_preset_normal)
    EqPresets.BASS_BOOST.id -> stringResource(R.string.player_eq_preset_bass)
    EqPresets.TREBLE_BOOST.id -> stringResource(R.string.player_eq_preset_treble)
    EqPresets.VOCAL.id -> stringResource(R.string.player_eq_preset_vocal)
    else -> stringResource(R.string.player_eq_preset_custom)
}

/** The band's frequency label, by index into the five EQ bands. */
private fun eqBandLabelRes(index: Int): Int = when (index) {
    0 -> R.string.player_eq_band_60
    1 -> R.string.player_eq_band_230
    2 -> R.string.player_eq_band_910
    3 -> R.string.player_eq_band_3600
    else -> R.string.player_eq_band_14000
}

/**
 * A section break inside a sheet — 12sp, Semibold, dimmed — where a second
 * SheetTitle would shout with the same weight as the sheet's own title.
 * Sheet titles name the sheet; sections organise what is inside it.
 */
@Composable
internal fun SheetSection(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White.copy(alpha = 0.6f),
        fontSize = brandSp(12),
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

/**
 * MovieBox subtitle sheet (24 Dec): language choices are full-width
 * pill rows over the still-playing video — selected jade-filled with
 * dark bold text + check, unselected dark glass with a hairline.
 * English-first ordering and every pick callback are unchanged;
 * landscape player logic untouched.
 */
@Composable
internal fun SubtitlePillRow(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .background(
                if (selected) MxBlue else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(50),
            )
            .border(
                RaddTokens.Border.Hairline,
                if (selected) MxBlue else Color.White.copy(alpha = 0.14f),
                RoundedCornerShape(50),
            )
            .then(if (enabled) Modifier.clickableNoRipple(onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                this.selected = selected
                if (!enabled) disabled()
            }
            .heightIn(min = MinControlTarget)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = when {
                selected -> MaterialTheme.colorScheme.onPrimary
                !enabled -> Color.White.copy(alpha = 0.4f)
                else -> Color.White
            },
            fontSize = brandSp(14),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            // Full language label wraps; never "English (…".
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_action_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Spacious pass — the one sheet row, unified on the [QualityRow] pattern:
 * heightIn(min = 48dp) with 12dp vertical padding, so every row across
 * More / Speed / Sleep / Tracks is 48dp instead of the ListItem's 56dp.
 * A selected row is filled, not just green text; a disabled row stays
 * visible and simply does not consume the press.
 */
@Composable
private fun SheetRow(label: String, selected: Boolean? = null, enabled: Boolean = true, thumbUrl: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .background(
                if (selected == true) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                MaterialTheme.shapes.small,
            )
            .then(if (enabled) Modifier.clickableNoRipple(onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (selected != null) this.selected = selected
                if (!enabled) disabled()
            }
            .heightIn(min = MinControlTarget)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // MX radio only on pick rows (selected != null): blue dot in a
        // ring when chosen, empty ring else. Action rows (Speed, PiP,
        // Lock...) carry no ring — an empty circle read as unselected.
        if (selected != null) {
            Box(
                Modifier.size(20.dp)
                    .border(RaddTokens.Border.Emphasis, if (selected) MxBlue else Color.White.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Box(Modifier.size(10.dp).background(MxBlue, CircleShape))
            }
            Spacer(Modifier.width(12.dp))
        }
        if (thumbUrl != null) {
            // Lane9: thumbUrl is the work's 2:3 poster — whole 36x54dp
            // poster, never the old 56x32dp middle slice of it.
            CatalogImage(
                url = thumbUrl,
                contentDescription = null,
                slotAspect = CardGeometry.POSTER_ASPECT,
                surface = com.raddstream.app.images.ImageSurface.Thumb, // Team5: 36dp queue poster
                fitWideArt = true,
                modifier = Modifier
                    .width(CardGeometry.PLAYER_QUEUE_POSTER_WIDTH_DP.dp)
                    .aspectRatio(CardGeometry.POSTER_ASPECT)
                    .clip(RaddTokens.Shape.Thumb),
            )
            Spacer(Modifier.width(12.dp))
        }
        Text(
            label,
            color = when {
                selected == true -> MxBlue
                !enabled -> Color.White.copy(alpha = 0.4f)
                else -> Color.White
            },
            fontSize = brandSp(14),
            // Critical row labels (audio, More) wrap in full.
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** One cell of a [SheetSegmentedRow]: label, selected state, tap. */
private data class SheetSegmentedCell(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * Spacious pass — one 48dp segmented row: N equal cells, each a 48dp tap
 * target, the selected one jade-filled with a check (the QualityRow
 * language). The Speed grid (3×2), the Sleep presets (4 across) and the
 * Font/Edge pickers (3 across) all ride it.
 */
@Composable
private fun SheetSegmentedRow(cells: List<SheetSegmentedCell>) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .heightIn(min = MinControlTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cells.forEach { cell ->
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = MinControlTarget)
                    .background(
                        if (cell.selected) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                        MaterialTheme.shapes.small,
                    )
                    .clickableNoRipple(cell.onClick)
                    .semantics(mergeDescendants = true) {
                        contentDescription = cell.label
                        this.selected = cell.selected
                    }
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (cell.selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_check),
                        contentDescription = null,
                        tint = MxBlue,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    cell.label,
                    color = if (cell.selected) MxBlue else Color.White,
                    fontSize = brandSp(14),
                    fontWeight = if (cell.selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One half-width 48dp cell of a grouped row (frame-step, ±10s). */
@Composable
private fun SheetCell(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clickableNoRipple(onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .heightIn(min = MinControlTarget)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = brandSp(14),
            // More pair labels fit by wrapping, not truncating.
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Spacious pass — two half-width 48dp cells in ONE row, so a scattered
 * pair (frame-step back/forward, ±10s) takes one row instead of two.
 * Every cell keeps its own action; nothing moves deeper.
 */
@Composable
private fun SheetTwoCells(
    leftLabel: String,
    onLeft: () -> Unit,
    rightLabel: String,
    onRight: () -> Unit,
) {
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (maxWidth < 360.dp) {
        // Narrow landscape panel: stack so each label gets full width.
        Column {
            SheetCell(label = leftLabel, onClick = onLeft, modifier = Modifier.fillMaxWidth())
            SheetCell(label = rightLabel, onClick = onRight, modifier = Modifier.fillMaxWidth())
        }
    } else Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .heightIn(min = MinControlTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SheetCell(label = leftLabel, onClick = onLeft, modifier = Modifier.weight(1f))
        SheetCell(label = rightLabel, onClick = onRight, modifier = Modifier.weight(1f))
    }
  }
}

/**
 * Two toggle cells (label + Switch each), for the Tracks sheet's
 * Stereo + Audio-only pair. Side by side when the sheet is wide;
 * stacked in the narrow landscape panel, where two switches left
 * each label ~60dp and truncated/overlapped (3834 Lane C).
 */
@Composable
private fun SheetTogglePair(
    leftLabel: String,
    leftChecked: Boolean,
    onLeftChange: (Boolean) -> Unit,
    rightLabel: String,
    rightChecked: Boolean,
    onRightChange: (Boolean) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 360.dp) {
            Column {
                SheetToggleRow(leftLabel, leftChecked, onLeftChange)
                SheetToggleRow(rightLabel, rightChecked, onRightChange)
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = MinControlTarget)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    leftLabel,
                    color = Color.White,
                    fontSize = brandSp(12),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    modifier = Modifier.semantics { contentDescription = leftLabel },
                    checked = leftChecked,
                    onCheckedChange = onLeftChange,
                    thumbContent = if (leftChecked) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    rightLabel,
                    color = Color.White,
                    fontSize = brandSp(12),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    modifier = Modifier.semantics { contentDescription = rightLabel },
                    checked = rightChecked,
                    onCheckedChange = onRightChange,
                    thumbContent = if (rightChecked) {
                        { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun SheetToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = MinControlTarget)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = brandSp(14),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Switch(
            modifier = Modifier.semantics { contentDescription = label },
            checked = checked,
            onCheckedChange = onChange,
            thumbContent = if (checked) {
                { Icon(painter = painterResource(R.drawable.ic_action_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else null,
        )
    }
}
