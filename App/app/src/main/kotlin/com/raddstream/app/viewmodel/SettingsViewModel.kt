package com.raddstream.app.viewmodel

import com.raddstream.app.data.entitledNow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.DataUsageTracker
import com.raddstream.app.data.RemoteConfigWatcher
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.Telemetry
import com.raddstream.app.data.UserRegion
import com.raddstream.app.network.friendlyNetworkError
import com.raddstream.app.network.isFallbackCleartextUrl
import com.raddstream.app.network.models.PanelDisclaimer
import com.raddstream.app.player.AudioBoost
import com.raddstream.app.player.AudioBoostUi
import com.raddstream.app.player.LanguageDefaults
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.share.LanShareRunner
import com.raddstream.app.share.LanShareStatus
import com.raddstream.app.sync.AccountMutation
import com.raddstream.app.sync.DeviceTrial
import com.raddstream.app.sync.LinkRefusal
import com.raddstream.app.sync.Refusal
import com.raddstream.app.sync.SyncAccountRepository
import com.raddstream.app.sync.ProfileLinkFiled
import com.raddstream.app.sync.SyncContract
import com.raddstream.app.sync.SyncReport
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope

enum class ImageQuality(val label: String) {
    AUTO("Auto"), HIGH("High"), MEDIUM("Medium"), LOW("Battery saver");

    companion object {
        /** A stored name we do not recognise is the default, not a crash on cold start. */
        fun valueOfOrDefault(name: String): ImageQuality =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class KeepTtl(val label: String, val hours: Int) {
    H3("3 hours", 3), H6("6 hours", 6);

    companion object {
        fun fromHours(hours: Int): KeepTtl = entries.firstOrNull { it.hours == hours } ?: H3
    }
}

/**
 * Playback/display preferences. Every row here is persisted through the app's own DataStore
 * ([ServerSettingsRepository]) and every row has a consumer: the player applies the audio
 * level and language, the theme applies dynamic colour, the image loader applies image
 * quality and the mobile-data switch, and the offline sweeper applies the keep duration.
 * That is the whole point of this type — a control whose value is forgotten on process
 * death, or whose value nothing ever reads, is a decoration, and the screen says so out
 * loud rather than shipping one.
 */
data class UserPreferences(
    val imageQuality: ImageQuality = ImageQuality.AUTO,
    /** Posters on mobile data: on by default (see ServerSettingsRepository). */
    val downloadOnMobileData: Boolean = true,
    /** Data Saver: on mobile data, titles start at 480p. Off by default. */
    val dataSaver: Boolean = false,
    /** Downloads start on Wi-Fi only. On by default. */
    val wifiOnlyDownloads: Boolean = true,
    /** A finished movie's download deletes itself. Off by default (user decision 04:42 PKT 20 Nov). */
    val autoDeleteWatched: Boolean = false,
    /** Smart Downloads: the next episode downloads itself on Wi-Fi. Off by default. */
    val smartDownloadsEnabled: Boolean = false,
    /** Lane C: auto episodes only at night (23:00-07:00). Off = any hour. */
    val smartDownloadScheduleEnabled: Boolean = false,
    /**
     * REA #5 (Netflix, Nov 2026): how much space Downloads For You may
     * use, in whole gigabytes. 2 GB by default — the middle of the 1 / 2
     * / 5 GB options, enough for a few episodes.
     */
    val downloadsForYouCapGb: Int = 2,
    val keepTtl: KeepTtl = KeepTtl.H3,
    val subtitleLang: String = SUBTITLE_DEFAULT,
    val dynamicColor: Boolean = false,
    /** The audio level in [AudioBoost]'s unit, already reduced to what this build can apply. */
    val audioBoost: Float = AudioBoost.BASELINE,
    /** The audio language in force — the stored pick, or the region's default when never set. */
    val audioLanguage: String = AUDIO_LANGUAGE_DEFAULT,
    /** F5a (Batch A): where [audioLanguage] came from — "your choice" or "<Region> default". */
    val audioProvenance: String = "Desi default",
    /** F5a (Batch A): where [subtitleLang] came from — "your choice" or "<Region> default". */
    val subtitleProvenance: String = "Desi default",
    /** Play the next episode on its own when this one ends (plan §5 step 10, D4: on). */
    val autoplayNext: Boolean = true,
    /** Let the Home hero move on its own (plan §5 step 10); off stops the carousel. */
    val autoplayPreviews: Boolean = true,
    /** PL-10: keep playing in a small window when the viewer leaves the player. On by default (VOD only). */
    val autoPip: Boolean = true,
    /** The rung a new title starts on when Play was Auto; "auto" = no default. */
    val defaultQuality: String = "auto",
    /** Subtitle text size, 50..200 % — the same number the player sheet's slider writes. */
    val subtitleSizePercent: Int = 100,
    /** APK4634: black plate behind subtitles — same store as player sheet. */
    val subtitleBackground: Boolean = true,
) {
    /**
     * The widest poster this install asks the image loader for, in pixels. This is the ONE
     * consumer of [imageQuality] and [downloadOnMobileData]: a smaller request is a
     * smaller download, which is what "Battery saver" and the mobile-data switch mean.
     */
    val posterMaxWidthPx: Int
        get() = when (imageQuality) {
            ImageQuality.HIGH -> 640
            ImageQuality.MEDIUM -> 400
            ImageQuality.LOW -> 240
            ImageQuality.AUTO -> if (downloadOnMobileData) 400 else 640
        }

    companion object {
        /** The chip label for the explicit "leave it to the player" pick, stored as the word itself. */
        const val AUDIO_LANGUAGE_DEFAULT = "Player default"
        val AUDIO_LANGUAGE_OPTIONS = listOf(
            // F23 (Batch B): Kannada joins the list — the catalog carries
            // Kannada titles, and the list had every other South Indian
            // language but this one.
            AUDIO_LANGUAGE_DEFAULT, "English", "Hindi", "Urdu", "Tamil", "Telugu", "Malayalam", "Kannada", "Japanese",
        )

        /** Subtitles start off — a catalog this mixed has no language worth guessing. */
        const val SUBTITLE_DEFAULT = "Off"
    }
}

/**
 * Data Saver mode (Dec 2026): the "Data used" readout under the Data Saver
 * row — what this session has used so far, and the all-time totals, split
 * into streamed (watching) and downloaded (saved files). The totals are the
 * persisted DataStore counters; the session numbers are this process's
 * counters, reset on launch. A zero total prints as "0 B", never a blank.
 */
data class DataUsageUi(
    val sessionStreamedBytes: Long = 0L,
    val sessionDownloadedBytes: Long = 0L,
    val totalStreamedBytes: Long = 0L,
    val totalDownloadedBytes: Long = 0L,
) {
    val sessionTotalBytes: Long get() = sessionStreamedBytes + sessionDownloadedBytes
    val totalBytes: Long get() = totalStreamedBytes + totalDownloadedBytes
}

/**
 * All-time must include this session, per kind — never session > all-time
 * on screen. Persisted+pending is the estimate; the session counter is a
 * floor (a reset/lagging persisted total, or a flush race, must not print
 * an impossible pair). Pure, so the invariant is testable.
 */
internal fun dataUsageUi(
    sessionStreamedBytes: Long,
    sessionDownloadedBytes: Long,
    persistedStreamedBytes: Long,
    pendingStreamedBytes: Long,
    persistedDownloadedBytes: Long,
    pendingDownloadedBytes: Long,
): DataUsageUi = DataUsageUi(
    sessionStreamedBytes = sessionStreamedBytes.coerceAtLeast(0L),
    sessionDownloadedBytes = sessionDownloadedBytes.coerceAtLeast(0L),
    totalStreamedBytes = maxOf(
        sessionStreamedBytes,
        persistedStreamedBytes + pendingStreamedBytes,
    ).coerceAtLeast(0L),
    totalDownloadedBytes = maxOf(
        sessionDownloadedBytes,
        persistedDownloadedBytes + pendingDownloadedBytes,
    ).coerceAtLeast(0L),
)

data class SettingsUiState(
    /** The address field's draft — what the viewer is typing, saved or not. */
    val serverUrl: String = "",
    /**
     * The address actually saved (or the shipped default). Null in fake
     * states that only set [serverUrl], where the draft is the saved
     * value by construction. The connected line, the reveal warnings and
     * the account card's no-server guard read THIS, never the draft:
     * typing an unsaved address must not relabel the catalog the app is
     * really talking to, and Cancel must be able to revert the draft.
     */
    val savedServerUrl: String? = null,
    /**
     * The address field stays hidden until the viewer asks to change it:
     * the saved address is a value this screen holds, never a line it
     * prints on sight. The status line below is the only thing shown.
     */
    val showServerField: Boolean = false,
    val isTesting: Boolean = false,
    val testMessage: String? = null,
    val testIsError: Boolean = false,
    val prefs: UserPreferences = UserPreferences(),
    /**
     * ST6 (2027 Settings round 2): a failed preference load — the supervised
     * [loadPersistedPrefs] sets this instead of leaving the screen on silent
     * defaults. Null means loaded (or not yet attempted). The screen shows the
     * J1 overlay-card error state with Retry while this is non-null.
     */
    val loadError: String? = null,
    val statusMessage: String? = null,
    /** Data Saver mode (Dec 2026): the "Data used" readout — see [DataUsageUi]. */
    val dataUsage: DataUsageUi = DataUsageUi(),
    /** The persisted LAN-share opt-in — the same value [com.raddstream.app.share.LanShareRunner] obeys. */
    val lanShareEnabled: Boolean = false,
    /** The socket's real state, read from the runner so the row never claims more than is true. */
    val lanShareStatus: LanShareStatus = LanShareStatus.Off,
    /** The OPTIONAL sync account. Signed out, this card is one line and one button. */
    val account: AccountUiState = AccountUiState(),
    /**
     * The membership summary the VIP card paints — collected from the sync
     * account's entitlement, never invented: null entitlement means "not
     * loaded yet", so the card shows the free line until the server answers.
     * vipUntilMillis is 0 when there is no VIP grant to date.
     */
    val planIsVip: Boolean = false,
    val planVipUntilMillis: Long = 0L,
    val planPaymentPending: Boolean = false,
    /**
     * Free launch: the VIP Membership card renders only while the
     * operator's quality gate is ON. The gate flag is the free-launch
     * switch — gate OFF means every viewer is premium, so the card (its
     * prices, payment instructions and upgrade button) hides. Defaults
     * false (gate off, the shipped default) until the panel says on.
     */
    val paywallVisible: Boolean = false,
    /**
     * The operator's published prices, in PKR, from the remote config — 0
     * means "not published", and the card hides the price line rather than
     * printing a zero. Fetched once when Settings opens; a failed fetch
     * leaves the last known values (0 on a fresh install).
     */
    val planMonthlyPkr: Int = 0,
    val planYearlyPkr: Int = 0,
    /**
     * The contact dialog's whole state. The message lives only until it is sent. */
    val contact: ContactUiState = ContactUiState(),
    /**
     * The regional-dub choice the onboarding screen wrote, normalized. Seeded with
     * [UserRegion.DEFAULT] because the store always answers a value — the card label below
     * shows which one, and tapping it opens the same screen the first install showed.
     */
    val userRegion: String = UserRegion.DEFAULT,
    /**
     * The operator's disclaimer, as last received. Empty text means "nothing
     * published" — the card says so instead of showing an empty dialog.
     */
    val disclaimer: PanelDisclaimer = PanelDisclaimer(),
    /** The disclaimer dialog the Settings card opens, if any. */
    val showDisclaimer: Boolean = false,
    /**
     * Tracking A: whether this install shares anonymous usage totals.
     * Null means the first-run dialog was never answered — the switch reads
     * off until it is, because "never asked" must not paint as a choice the
     * viewer made.
     */
    val analyticsConsent: Boolean? = null,
    /**
     * Device prober (design §5): the viewer's own "Help keep links
     * working" switch. Defaults ON — the prober runs unless the viewer
     * turns it off. Turning it off stops assignments and reports; it
     * changes nothing else about the app.
     */
    val probeEnabled: Boolean = false,
    val helperRewardHours: Int = 4,
    val helperRewardTasks: Int = 10,
    val helperRewardEnabled: Boolean = true,
    /** Installed helper-pack version; 0 = no pack on this phone. */
    val helperPackVersion: Int = 0,
    val serverConnected: Boolean? = null,
) {
    /** The catalog in force — see [savedServerUrl]. */
    val effectiveServerUrl: String get() = savedServerUrl ?: serverUrl
}

/**
 * The account card's whole state, and the reason the card can stay honest.
 *
 * [revealedKey] is the only place a full code exists in UI state. It is filled by exactly two code
 * paths — a code this screen's own button just minted, and a code the launch trial minted that this
 * card has not shown yet — and both clear it on the same tap, so a credential is never kept on
 * screen after the viewer said they had written it down. The second path is the one exception to
 * "never read back out of storage", and it exists because the trial mints while no screen is open:
 * without it the app would have created an account whose code nobody could ever see.
 * [keyHint] is what the card falls back to: a partial preview, which is enough to tell two
 * accounts apart and is not a usable code.
 * [keyHint] is what the card falls back to: a partial preview, which is enough to tell two
 * accounts apart and is not a usable code.
 *
 * [accountLabel] is the only other account text this card paints, and it is the opposite of a
 * key in every respect: the viewer typed it about themselves, it is sent nowhere, and nothing
 * that authorizes a request reads it. [labelInput] is the unfinished edit of the same value.
 */
data class AccountUiState(
    val signedIn: Boolean = false,
    val revealedKey: String? = null,
    val keyHint: String = "",
    val quickInput: String = "",
    val accountLabel: String = "",
    val labelInput: String = "",
    /**
     * True once the viewer has typed in the label field. The field shows
     * [labelInput] while touched (so deleting the last character really
     * empties it) and [accountLabel] before that (so a stored label
     * paints without the ViewModel having to seed the input).
     */
    val labelInputTouched: Boolean = false,
    val isBusy: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val lastReport: SyncReport? = null,
    /**
     * Seconds left on the server's trial answer, or null when this install has never been granted
     * one. Null and 0.0 are different statements — "nothing was ever given" versus "it ran out" —
     * and the card must not confuse them, because the second one is a claim about a grant.
     */
    val trialSecondsLeft: Double? = null,
    val showLinkForm: Boolean = false,
    val linkName: String = "",
    val linkPhone: String = "",
    /** Lives only while the form is open, and is cleared the moment the call is made. */
    val linkPin: String = "",
    val isLinking: Boolean = false,
    val linkMessage: String? = null,
    val linkMessageIsError: Boolean = false,
) {
    /** Whole days to show, or null when there is no trial to count. */
    val trialDays: Int? get() = trialSecondsLeft?.let { DeviceTrial.daysRemaining(it) }

    /** True when a trial was granted here and has run out. */
    val trialExpired: Boolean get() = trialSecondsLeft != null && trialSecondsLeft <= 0.0
}

/**
 * The contact dialog's whole state. The in-app form (category, subject,
 * body, email, POST /api/v1/contact) is gone — removal candidate 7, Dec
 * 2026: the dialog replaced it, so the form had no UI left and its submit
 * path was dead code. What remains is what the dialog itself needs: whether
 * it is open, and the one-line answer the card keeps. The endpoint stays
 * in the API — Help's report and Detail's broken-stream report still
 * POST to it.
 */
data class ContactUiState(
    val showForm: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: ServerSettingsRepository,
    private val catalogRepository: CatalogRepository,
    private val lanShareRunner: LanShareRunner,
    private val syncAccountRepository: SyncAccountRepository,
    private val dataUsageTracker: DataUsageTracker,
    private val remoteConfigWatcher: RemoteConfigWatcher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState = _uiState.asStateFlow()

    init {
        loadServerUrl()
        loadPersistedPrefs()
        observeLanShare()
        observeAccount()
        observeTrial()
        observePlan()
        // Free launch: the quality-gate flag is the free-launch switch.
        // Gate OFF hides the VIP Membership card on Settings.
        viewModelScope.launch {
            settingsRepository.qualityGateEnabled.collect { enabled ->
                _uiState.update { it.copy(paywallVisible = enabled) }
            }
        }
    }

    /**
     * The account card reads the stored key rather than a copy of it, so a sign-in made on
     * another screen (or a sign-out forced by the server refusing a key mid-sync) is reflected
     * here the moment it happens. Only [AccountUiState.signedIn] and the preview are derived from
     * storage. The full key reaches this screen by exactly two routes: the one this screen's own
     * button just minted, and — see the flag below — the one the launch trial minted while no
     * screen was open, which is the last moment that plaintext will ever exist.
     */
    private fun observeAccount() {
        viewModelScope.launch {
            // A5: the first read is the only one that can tell "opened
            // already signed in" from "signed in just now" — a key that
            // arrives later is a sign-in, and quickSignIn already syncs
            // on that path, so only the first read may trigger the
            // automatic sync below.
            var firstKeyRead = true
            var previousKey: String? = null
            var sawKey = false
            syncAccountRepository.syncKey.collect { key ->
                val usable = key?.takeIf { it.isNotBlank() }
                val keyChanged = sawKey && usable != previousKey
                sawKey = true
                previousKey = usable
                // One-shot: a key the launch trial minted while no screen was open. Cleared by
                // hideRevealedKey, so this branch can only ever fire the first time the card is
                // opened after that mint — which is the point, and the reason it is a flag in
                // storage rather than a field in this state.
                val unseenMint = usable != null && syncAccountRepository.trialKeyUnseen.first()
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            signedIn = usable != null,
                            keyHint = SyncContract.keyPreview(usable),
                            // A revealed code belongs to the key that
                            // minted it: sign-out (anywhere) or a switch
                            // to another account drops it from state at
                            // once, never leaving a full credential on
                            // screen for an account no longer held.
                            revealedKey = when {
                                unseenMint -> usable
                                usable == null || keyChanged -> null
                                else -> it.account.revealedKey
                            },
                            lastReport = if (usable == null) null else it.account.lastReport,
                        ),
                    )
                }
                if (firstKeyRead) {
                    firstKeyRead = false
                    if (usable != null) syncOnOpen()
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.accountLabel.collect { label ->
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            accountLabel = label.orEmpty(),
                            labelInput = if (it.account.labelInputTouched) {
                                it.account.labelInput
                            } else {
                                label.orEmpty()
                            },
                        ),
                    )
                }
            }
        }
    }

    /**
     * The trial countdown, read the way every other stored value here is read: collected, not
     * sampled, so a grant that landed while this screen was closed shows up on the next open.
     * [DeviceTrial.secondsRemaining] does the arithmetic against the instant the server's answer
     * was read, which is what makes a wrong wall clock change nothing.
     */
    private fun observeTrial() {
        viewModelScope.launch {
            settingsRepository.trialRecordedAtMs.collect { recordedAtMs ->
                val seconds = if (recordedAtMs <= 0L) {
                    null
                } else {
                    DeviceTrial.secondsRemaining(
                        storedSecondsRemaining = settingsRepository.trialSecondsRemaining.first(),
                        storedAtMs = recordedAtMs,
                        nowMs = com.raddstream.app.data.TrustedClock.nowMs(),
                    )
                }
                _uiState.update { it.copy(account = it.account.copy(trialSecondsLeft = seconds)) }
            }
        }
    }

    /**
     * The membership summary for the VIP card: the entitlement the sync
     * account already collects (a VIP grant is server truth, never a local
     * guess) plus the operator's published prices from the remote config.
     * Both are best-effort — a null entitlement means "not loaded yet" and
     * a failed price fetch leaves 0, which the card reads as "not published".
     */
    private fun observePlan() {
        viewModelScope.launch {
            syncAccountRepository.entitlement.collect { entitlement ->
                _uiState.update {
                    it.copy(
                        planIsVip = entitlement.entitledNow(),
                        planVipUntilMillis = ((entitlement?.vipUntil ?: 0.0) * 1000).toLong(),
                        planPaymentPending = entitlement?.pending == true,
                    )
                }
            }
        }
        viewModelScope.launch {
            runCatching { catalogRepository.getRemoteConfig() }.onFailure { _uiState.update { it.copy(serverConnected = false) } }.onSuccess { config ->
                _uiState.update {
                    it.copy(
                        planMonthlyPkr = config.vip.monthlyPkr.takeIf { price -> price > 0 } ?: 0,
                        planYearlyPkr = config.vip.yearlyPkr.takeIf { price -> price > 0 } ?: 0,
                        serverConnected = true,
                    )
                }
            }
        }
    }

    /**
     * Settings review (Nov 2026, D4): the stats fetch is gone. The screen
     * never rendered the counts — its own comment says works/releases/links
     * are the operator's numbers, not something a viewer needs to see — so
     * the fetch ran on every open for a state nobody read. What stays is
     * the server URL load, which the account card's no-server guard and the
     * server card both read. `testAndSaveServer` keeps its own fetch: its
     * result becomes the connection notice.
     */
    private fun loadServerUrl() {
        viewModelScope.launch {
            // Collected, not sampled once: a save from another surface
            // must move the saved value here too. The draft only follows
            // while the field is closed — an open field holds the
            // viewer's typing, and a late emission must never overwrite it.
            settingsRepository.serverUrl.collect { stored ->
                val url = stored ?: ""
                _uiState.update {
                    it.copy(
                        savedServerUrl = url,
                        serverUrl = if (it.showServerField) it.serverUrl else url,
                    )
                }
            }
        }
    }

    /**
     * Every row in the Playback & Display card, collected rather than sampled so a value
     * written anywhere shows up here immediately, and so a tap survives process death.
     * These twelve flows are the whole preference layer: the player, the theme, the image
     * loader, the offline sweeper and the release selector each read the same stored values,
     * which is what makes a chip here a setting rather than a decoration.
     */
    /**
     * ST6 (2027 Settings round 2): the preference load is supervised — one
     * launch owns all nineteen collectors, so a failing flow cancels the rest
     * and surfaces [SettingsUiState.loadError] instead of leaving the screen on
     * silent defaults. Retry re-runs the whole load. Cancellation (a retry, or
     * the ViewModel going away) is rethrown, never reported as a load failure.
     */
    private var prefsLoadJob: Job? = null

    private fun loadPersistedPrefs() {
        prefsLoadJob?.cancel()
        prefsLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(loadError = null) }
            try {
                coroutineScope {
                    launch {
                        settingsRepository.audioBoostLevel.collect { level ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(audioBoost = AudioBoostUi.offeredLevel(level))) }
                        }
                    }
                    launch {
                        // The chips show the language in force, not the stored word: a viewer who never
                        // chose still sees their region's default (Desi: Hindi audio, English subtitles),
                        // because that is what the player will actually play. One combine, not three
                        // collectors, so a region change and a language change can never show a half-old
                        // pair — the audio row and the subtitle row always answer the same region.
                        combine(
                            settingsRepository.userRegion,
                            settingsRepository.preferredAudioLanguage,
                            settingsRepository.preferredSubtitleLanguage,
                        ) { region, audio, subtitle ->
                            // F5a: the provenance rides with the effective value, decided by the
                            // same stored-vs-blank rule — a stored word is the viewer's pick,
                            // a blank means the region's default is speaking.
                            Triple(
                                LanguageDefaults.effectiveAudioLanguage(audio, region)
                                    ?: UserPreferences.AUDIO_LANGUAGE_DEFAULT,
                                LanguageDefaults.effectiveSubtitleLanguage(subtitle, region)
                                    ?: UserPreferences.SUBTITLE_DEFAULT,
                                Pair(provenanceOf(audio, region), provenanceOf(subtitle, region)),
                            )
                        }.collect { (audio, subtitle, provenances) ->
                            _uiState.update {
                                it.copy(
                                    prefs = it.prefs.copy(
                                        audioLanguage = audio,
                                        subtitleLang = subtitle,
                                        audioProvenance = provenances.first,
                                        subtitleProvenance = provenances.second,
                                    ),
                                )
                            }
                        }
                    }
                    launch {
                        settingsRepository.imageQualityChoice.collect { choice ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(imageQuality = ImageQuality.valueOfOrDefault(choice))) }
                        }
                    }
                    launch {
                        settingsRepository.mobileDataAllowed.collect { allowed ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(downloadOnMobileData = allowed)) }
                        }
                    }
                    launch {
                        settingsRepository.dataSaver.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(dataSaver = enabled)) }
                        }
                    }
                    launch {
                        settingsRepository.wifiOnlyDownloads.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(wifiOnlyDownloads = enabled)) }
                        }
                    }
                    // Data Saver mode (Dec 2026): the "Data used" readout —
                    // the persisted all-time totals plus this session's
                    // counters, streamed and downloaded separately.
                    launch {
                        combine(
                            settingsRepository.dataUsageStreamedBytes,
                            settingsRepository.dataUsageDownloadedBytes,
                            dataUsageTracker.sessionUsage,
                        ) { totalStreamed, totalDownloaded, session ->
                            dataUsageUi(
                                sessionStreamedBytes = session.sessionStreamedBytes,
                                sessionDownloadedBytes = session.sessionDownloadedBytes,
                                persistedStreamedBytes = totalStreamed,
                                pendingStreamedBytes = session.pendingStreamedBytes,
                                persistedDownloadedBytes = totalDownloaded,
                                pendingDownloadedBytes = session.pendingDownloadedBytes,
                            )
                        }.collect { usage ->
                            _uiState.update { it.copy(dataUsage = usage) }
                        }
                    }
                    launch {
                        settingsRepository.autoDeleteWatched.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(autoDeleteWatched = enabled)) }
                        }
                    }
                    launch {
                        settingsRepository.smartDownloadsEnabled.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(smartDownloadsEnabled = enabled)) }
                        }
                    }
                    launch {
                        settingsRepository.smartDownloadSchedule.collect { schedule ->
                            _uiState.update {
                                it.copy(prefs = it.prefs.copy(
                                    smartDownloadScheduleEnabled = schedule.enabled,
                                ))
                            }
                        }
                    }
                    launch {
                        settingsRepository.downloadsForYouCapGb.collect { gb ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(downloadsForYouCapGb = gb)) }
                        }
                    }
                    launch {
                        settingsRepository.keepTtlHours.collect { hours ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(keepTtl = KeepTtl.fromHours(hours))) }
                        }
                    }
                    launch {
                        settingsRepository.dynamicColorEnabled.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(dynamicColor = enabled)) }
                        }
                    }
                    // Player defaults (plan §5 step 10): the autoplay switches, the standing
                    // default quality, and the subtitle size the player sheet's slider also writes.
                    launch {
                        settingsRepository.autoplayNext.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(autoplayNext = enabled)) }
                        }
                    }
                    launch {
                        settingsRepository.autoplayPreviews.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(autoplayPreviews = enabled)) }
                        }
                    }
                    // PL-10: the auto-PiP switch the player obeys when the viewer leaves mid-title.
                    launch {
                        settingsRepository.autoPip.collect { enabled ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(autoPip = enabled)) }
                        }
                    }
                    launch {
                        settingsRepository.defaultQuality.collect { band ->
                            _uiState.update { it.copy(prefs = it.prefs.copy(defaultQuality = band)) }
                        }
                    }
                    launch {
                        settingsRepository.subtitleStyle.collect { style ->
                            _uiState.update {
                                it.copy(
                                    prefs = it.prefs.copy(
                                        subtitleSizePercent = style.sizePercent,
                                        subtitleBackground = style.textBackground,
                                    ),
                                )
                            }
                        }
                    }
                    // Collected, not sampled: the region screen this row opens writes the same key, so the
                    // label a viewer comes back to must already be the one they just chose.
                    launch {
                        settingsRepository.userRegion.collect { region ->
                            _uiState.update { it.copy(userRegion = region) }
                        }
                    }
                    // The disclaimer card shows what the last poll brought in, the same
                    // way the region row does: a new version the operator publishes
                    // appears here without the viewer having to reopen the app.
                    launch {
                        settingsRepository.disclaimer.collect { disclaimer ->
                            _uiState.update { it.copy(disclaimer = disclaimer) }
                        }
                    }
                    // Tracking A: the totals switch shows the viewer's own answer, and
                    // follows it when the first-run dialog is answered while Settings is
                    // open behind it.
                    launch {
                        settingsRepository.analyticsConsent.collect { consent ->
                            _uiState.update { it.copy(analyticsConsent = consent) }
                        }
                    }
                    // Device prober: the "Help keep links working" switch shows
                    // the viewer's own stored answer.
                    launch {
                        settingsRepository.probeUserEnabled.collect { enabled ->
                            _uiState.update { it.copy(probeEnabled = enabled) }
                        }
                    }
                    launch {
                        val v = runCatching {
                            settingsRepository.helperPackStore()
                                .installedVersion()
                        }.getOrDefault(0)
                        _uiState.update { it.copy(helperPackVersion = v) }
                    }
                    launch {
                        settingsRepository.panelControl.collect { pc ->
                            _uiState.update { it.copy(
                                helperRewardHours = pc.design.helperRewardHoursPerDay,
                                helperRewardTasks = pc.design.helperRewardRequiredTasks,
                                helperRewardEnabled = pc.design.helperRewardEnabled,
                            ) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loadError = "Couldn't load your settings. Your saved choices are " +
                            "still on this device — try again.",
                    )
                }
            }
        }
    }

    /** ST6: the error overlay's Retry re-runs the supervised preference load. */
    fun retryLoadPrefs() {
        loadPersistedPrefs()
    }

    /** Open the disclaimer text this install has on file. */
    fun openDisclaimer() {        _uiState.update { it.copy(showDisclaimer = true) }
    }

    /** Close the disclaimer dialog. Reading it here does not accept it: acceptance happens only on the first-run dialog, once per version. */
    fun closeDisclaimer() {
        _uiState.update { it.copy(showDisclaimer = false) }
    }

    /**
     * Tracking A: change the totals answer from Settings. The snapshot is
     * refreshed at once, so turning totals off stops the next request's
     * headers without a restart, and turning them on mints the install id
     * and starts counting from that moment — never retroactively.
     */
    fun setAnalyticsConsent(accepted: Boolean) {
        persistSetting {
            settingsRepository.saveAnalyticsConsent(accepted)
            Telemetry.refresh(settingsRepository)
        }
    }

    /**
     * One preference write with an honest failure: a store write that
     * throws used to crash the ViewModel scope (or, where the state was
     * optimistic, leave the screen showing a value that was never
     * saved). Now the viewer is told, and the preference collectors are
     * re-run so the rows repaint from what is actually stored.
     */
    private fun persistSetting(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(statusMessage = "Couldn't save that setting — it was not changed.")
                }
                loadPersistedPrefs()
            }
        }
    }

    /**
     * Device prober: the viewer's own "Help keep links working" switch.
     * Turning it off stops assignments and reports — the coordinator
     * reads this flow on every run — and changes nothing else. The
     * state update is optimistic; the store is the source of truth and
     * the collector below corrects it on the next emission.
     */
    fun setProbeEnabled(enabled: Boolean) {
        val previous = _uiState.value.probeEnabled
        _uiState.update { it.copy(probeEnabled = enabled) }
        viewModelScope.launch {
            try {
                settingsRepository.saveProbeUserEnabled(enabled)
                if (!enabled) {
                    // User OFF = zero access: pack deleted at once.
                    runCatching {
                        settingsRepository.helperPackStore().deleteAll()
                    }
                    _uiState.update { it.copy(helperPackVersion = 0) }
                } else {
                    // User ON: re-read config now so a published pack
                    // downloads without waiting for the next poll.
                    remoteConfigWatcher.refreshNow()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        probeEnabled = if (it.probeEnabled == enabled) previous else it.probeEnabled,
                        statusMessage = "Couldn't save that setting — it was not changed.",
                    )
                }
            }
        }
    }

    /** Delete the optional helper pack from this phone. */
    fun deleteHelperPack() {
        viewModelScope.launch {
            runCatching { settingsRepository.helperPackStore().deleteAll() }
            _uiState.update { it.copy(helperPackVersion = 0) }
        }
    }

    /**
     * LAN share: the switch reads the persisted preference (the single source the runner also obeys),
     * and the status line reads the socket's real state from the runner. Both are collected, never
     * sampled, so the row reflects what is actually bound the moment it changes — including on another
     * screen or after a restart — rather than what was last tapped here.
     */
    private fun observeLanShare() {
        viewModelScope.launch {
            settingsRepository.lanShareEnabled.collect { enabled ->
                _uiState.update { it.copy(lanShareEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            lanShareRunner.status.collect { status ->
                _uiState.update { it.copy(lanShareStatus = status) }
            }
        }
    }

    /**
     * Turn LAN sharing on or off. The ViewModel is the only writer of this preference — the socket
     * itself is owned by the Application's [com.raddstream.app.share.LanShareRunner], which reacts to
     * this exact stored value, so the UI never reaches a network stack directly.
     */
    fun setLanShareEnabled(value: Boolean) {
        val previous = _uiState.value.lanShareEnabled
        _uiState.update { it.copy(lanShareEnabled = value) }
        viewModelScope.launch {
            try {
                settingsRepository.saveLanShareEnabled(value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        lanShareEnabled = if (it.lanShareEnabled == value) previous else it.lanShareEnabled,
                        statusMessage = "Couldn't save that setting — it was not changed.",
                    )
                }
            }
        }
    }

    fun onServerUrlChanged(newUrl: String) {
        _uiState.update { it.copy(serverUrl = newUrl, testMessage = null, testIsError = false) }
    }

    /** Open the address field: the viewer's explicit choice to see and change it. */
    fun revealServerField() {
        _uiState.update { it.copy(showServerField = true) }
    }

    /**
     * Settings review (Nov 2026, D6): the field is a door that closes.
     * Cancel returns to the "Connected." summary line, and
     * a successful Save closes it too — the calm default Audit #51
     * built must survive one tap on Change.
     */
    fun hideServerField() {
        // Cancel reverts the draft to the saved address — an unsaved
        // edit must not linger as if it were the catalog in force.
        _uiState.update {
            it.copy(
                showServerField = false,
                serverUrl = it.effectiveServerUrl,
                testMessage = null,
                testIsError = false,
            )
        }
    }

    fun testAndSaveServer() {
        if (_uiState.value.isTesting) return
        val url = _uiState.value.serverUrl.trim()
        if (url.isBlank()) {
            _uiState.update {
                it.copy(testMessage = "Enter an address first.", testIsError = true)
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isTesting = true, testMessage = null) }
            try {
                // B1: the success line prints no count — the stored total
                // is not a browsable count. A save that works says only
                // that the catalog is connected.
                catalogRepository.testAndSaveServer(url)
                _uiState.update {
                    // The viewer may have kept typing while the test ran:
                    // the saved address is the tested one, and the newer
                    // draft stays open and unsaved rather than being
                    // closed over with a success line it did not earn.
                    val draftUnchanged = it.serverUrl.trim() == url
                    it.copy(
                        isTesting = false,
                        savedServerUrl = url,
                        serverUrl = if (draftUnchanged) url else it.serverUrl,
                        testMessage = if (draftUnchanged) "Connected." else null,
                        testIsError = false,
                        showServerField = if (draftUnchanged) false else it.showServerField,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(isTesting = false, testMessage = friendlyNetworkError(ex, "Could not connect."), testIsError = true)
                }
            }
        }
    }

    fun setImageQuality(value: ImageQuality) {
        updatePrefs { it.copy(imageQuality = value) }
        persistSetting { settingsRepository.saveImageQualityChoice(value.name) }
    }

    fun setDownloadOnMobileData(value: Boolean) {
        updatePrefs { it.copy(downloadOnMobileData = value) }
        persistSetting { settingsRepository.saveMobileDataAllowed(value) }
    }

    fun setDataSaver(value: Boolean) {
        updatePrefs { it.copy(dataSaver = value) }
        persistSetting { settingsRepository.saveDataSaver(value) }
    }

    fun setWifiOnlyDownloads(value: Boolean) {
        updatePrefs { it.copy(wifiOnlyDownloads = value) }
        persistSetting { settingsRepository.saveWifiOnlyDownloads(value) }
    }

    fun setAutoDeleteWatched(value: Boolean) {
        updatePrefs { it.copy(autoDeleteWatched = value) }
        persistSetting { settingsRepository.saveAutoDeleteWatched(value) }
    }

    fun setSmartDownloadsEnabled(value: Boolean) {
        updatePrefs { it.copy(smartDownloadsEnabled = value) }
        persistSetting { settingsRepository.saveSmartDownloadsEnabled(value) }
    }

    /** Lane C: night-only window for automatic episodes. */
    fun setSmartDownloadScheduleEnabled(value: Boolean) {
        updatePrefs { it.copy(smartDownloadScheduleEnabled = value) }
        persistSetting { settingsRepository.saveSmartDownloadScheduleEnabled(value) }
    }

    /** REA #5: the Downloads For You budget, in whole gigabytes (1 / 2 / 5). */
    fun setDownloadsForYouCapGb(gb: Int) {
        val safe = if (gb in listOf(1, 2, 5)) gb else 2
        updatePrefs { it.copy(downloadsForYouCapGb = safe) }
        persistSetting { settingsRepository.saveDownloadsForYouCapGb(safe) }
    }

    fun setKeepTtl(value: KeepTtl) {
        updatePrefs { it.copy(keepTtl = value) }
        persistSetting { settingsRepository.saveKeepTtlHours(value.hours) }
    }

    /**
     * The persisted audio level. Written straight through to the same store the player
     * reads, so a mix made here is the mix the next playback starts with — and the caption
     * the screen shows comes from [AudioBoostUi.honestSummary], which states the applied
     * total: the part above the player's 100% ceiling is applied by the enhancement
     * processor, so the applied value is the requested level.
     *
     * ST-8 (Dec 2026): the slider calls [previewAudioBoost] on every drag
     * tick and this one only on release — a drag used to persist every
     * tick. The preview moves the painted level; only this writes the store.
     */
    fun setAudioBoost(level: Float) {
        val safe = AudioBoostUi.offeredLevel(level)
        updatePrefs { it.copy(audioBoost = safe) }
        persistSetting { settingsRepository.saveAudioBoostLevel(safe) }
    }

    /** ST-8 (Dec 2026): the drag preview — state only, no store write. */
    fun previewAudioBoost(level: Float) {
        updatePrefs { it.copy(audioBoost = AudioBoostUi.offeredLevel(level)) }
    }

    /**
     * Player defaults (plan §5 step 10, P36). Each one writes straight through to the
     * same store its consumer reads — the player for autoplay-next and default quality,
     * the Home hero for autoplay-previews, the subtitle renderer for size — so a switch
     * here is a setting, not a decoration.
     */
    fun setAutoplayNext(enabled: Boolean) {
        updatePrefs { it.copy(autoplayNext = enabled) }
        persistSetting { settingsRepository.saveAutoplayNext(enabled) }
    }

    fun setAutoplayPreviews(enabled: Boolean) {
        updatePrefs { it.copy(autoplayPreviews = enabled) }
        persistSetting { settingsRepository.saveAutoplayPreviews(enabled) }
    }

    /** P2-5: the auto-PiP switch — on by default for VOD; the system setting still wins at entry time. */
    fun setAutoPip(enabled: Boolean) {
        updatePrefs { it.copy(autoPip = enabled) }
        persistSetting { settingsRepository.saveAutoPip(enabled) }
    }

    fun setDefaultQuality(band: String) {
        updatePrefs { it.copy(defaultQuality = band) }
        persistSetting { settingsRepository.saveDefaultQuality(band) }
    }

    /**
     * The subtitle size, 50..200 % — the same number the player sheet's slider writes.
     *
     * ST-8 (Dec 2026): the slider calls [previewSubtitleSize] on every drag
     * tick and this one only on release — a drag used to persist every tick.
     */
    fun setSubtitleSize(percent: Int) {
        val safe = percent.coerceIn(50, 200)
        updatePrefs { it.copy(subtitleSizePercent = safe) }
        // One atomic store edit: the old read-then-write could clobber a
        // style change the player sheet made in between.
        persistSetting { settingsRepository.saveSubtitleSizePercent(safe) }
    }

    /** APK4634: subtitle black plate, atomic in the style store. */
    fun setSubtitleBackground(enabled: Boolean) {
        updatePrefs { it.copy(subtitleBackground = enabled) }
        persistSetting { settingsRepository.saveSubtitleBackground(enabled) }
    }

    /** ST-8 (Dec 2026): the drag preview — state only, no store write. */
    fun previewSubtitleSize(percent: Int) {
        updatePrefs { it.copy(subtitleSizePercent = percent.coerceIn(50, 200)) }
    }

    private fun updatePrefs(transform: (UserPreferences) -> UserPreferences) {
        _uiState.update { it.copy(prefs = transform(it.prefs)) }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // ── The optional sync account ────────────────────────────────────────────────

    /**
     * Create an account on the connected catalog. The answer's code is put into UI state exactly
     * once, by this call and by no other path, because the catalog only ever sends it here.
     */
    fun createAccount() {
        if (noServerYet()) return
        accountAction { syncAccountRepository.createAccount() }
    }

    /**
     * One tap: sign in with a 16-character account code the viewer already holds, then pull the
     * library down immediately. The sign-in answer alone would leave a second device
     * signed in but empty until the next open, which is exactly the wait this flow exists to
     * remove. A failed first sync does not undo the sign-in.
     *
     * The optional label is written whether or not the code opened anything: it is a note the
     * viewer typed about themselves, not part of the credential, so a refused sign-in keeps it.
     */
    fun quickSignIn() {
        if (noServerYet()) return
        val candidate = _uiState.value.account.quickInput
        if (candidate.isBlank() || _uiState.value.account.isBusy) return
        _uiState.update { it.copy(account = it.account.copy(isBusy = true, message = null)) }
        viewModelScope.launch {
            try {
            // The label is written before the key is asked about, and stays whatever it is on a
            // refusal: it is a note the viewer typed about themselves, not part of the credential.
            persistAccountLabel(_uiState.value.account.labelInput)
            when (val outcome = syncAccountRepository.quickSignIn(candidate)) {
                is AccountMutation.SignedIn -> {
                    val report = syncAccountRepository.syncNow()
                    // A sync that hit a 401/404 drops the key; do not leave the card claiming
                    // a sign-in the storage no longer backs.
                    val stillSignedIn = syncAccountRepository.signedIn.first()
                    _uiState.update {
                        it.copy(
                            account = it.account.copy(
                                isBusy = false,
                                signedIn = stillSignedIn,
                                revealedKey = null,
                                quickInput = "",
                                lastReport = report,
                                message = if (stillSignedIn) {
                                    syncSentence(
                                        report,
                                        paused = syncAccountRepository.isPaused,
                                        signedIn = true,
                                    )
                                } else {
                                    refusalSentence(Refusal.SIGNED_OUT)
                                },
                                messageIsError = !stillSignedIn || !report.completed,
                            ),
                        )
                    }
                }
                is AccountMutation.Refused -> _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isBusy = false,
                            message = refusalSentence(outcome.reason),
                            messageIsError = true,
                        ),
                    )
                }
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isBusy = false,
                            message = refusalSentence(Refusal.OFFLINE),
                            messageIsError = true,
                        ),
                    )
                }
            }
        }
    }

    /**
     * The card's own precondition: an account is a row on the connected catalog, so without a
     * catalog there is nothing to ask. Checked here rather than deep in the sync layer, because
     * this screen is the one place that knows whether the URL field has anything in it.
     */
    private fun noServerYet(): Boolean {
        if (_uiState.value.effectiveServerUrl.isNotBlank()) return false
        _uiState.update {
            it.copy(
                account = it.account.copy(
                    message = refusalSentence(Refusal.NO_SERVER),
                    messageIsError = true,
                ),
            )
        }
        return true
    }

    fun onQuickInputChanged(value: String) {
        _uiState.update { it.copy(account = it.account.copy(quickInput = value, message = null)) }
    }

    fun onAccountLabelChanged(value: String) {
        _uiState.update {
            it.copy(account = it.account.copy(labelInput = value, labelInputTouched = true))
        }
    }

    /**
     * "Save what I am called": the optional label, on its own, without touching the key.
     *
     * A label is display data — it is never sent and no decision reads it — so a failed write
     * costs a name on a card and must not be reported as a sign-in problem. The canonical form
     * is echoed back into the field so what is stored is what the viewer sees.
     */
    fun saveAccountLabel() {
        viewModelScope.launch { persistAccountLabel(_uiState.value.account.labelInput) }
    }

    /** The one writer of the label. Returns the value that ended up stored, null for "none". */
    private suspend fun persistAccountLabel(raw: String?): String? {
        val label = SyncContract.accountLabel(raw)
        runCatching { settingsRepository.saveAccountLabel(label) }
        _uiState.update {
            it.copy(
                account = it.account.copy(
                    accountLabel = label.orEmpty(),
                    labelInput = label.orEmpty(),
                    labelInputTouched = false,
                ),
            )
        }
        return label
    }

    /**
     * Drop the full code on this screen; the preview stays, the credential does not linger. This is
     * also what retires a trial-minted code's one-shot: the flag is cleared here and nowhere else,
     * so a code the launch minted can be shown exactly once from storage.
     */
    fun hideRevealedKey() {
        _uiState.update { it.copy(account = it.account.copy(revealedKey = null)) }
        viewModelScope.launch {
            try {
                syncAccountRepository.acknowledgeTrialKeyShown()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The code is hidden either way; a failed flag write only
                // risks showing it once more, never a crash on leaving.
            }
        }
    }

    // ── the phone + PIN profile link ─────────────────────────────────────────────

    fun openLinkForm() {
        _uiState.update {
            it.copy(
                account = it.account.copy(
                    showLinkForm = true,
                    linkMessage = null,
                    linkMessageIsError = false,
                ),
            )
        }
    }

    /** Closing wipes the PIN and the phone: nothing the viewer typed for one attempt lingers. */
    fun closeLinkForm() {
        _uiState.update {
            it.copy(
                account = it.account.copy(
                    showLinkForm = false,
                    linkName = "",
                    linkPhone = "",
                    linkPin = "",
                    linkMessage = null,
                ),
            )
        }
    }

    fun onLinkNameChanged(value: String) {
        _uiState.update { it.copy(account = it.account.copy(linkName = value, linkMessage = null)) }
    }

    fun onLinkPhoneChanged(value: String) {
        _uiState.update { it.copy(account = it.account.copy(linkPhone = value, linkMessage = null)) }
    }

    fun onLinkPinChanged(value: String) {
        _uiState.update { it.copy(account = it.account.copy(linkPin = value, linkMessage = null)) }
    }

    /**
     * Send the three fields to `profile-link`. The value of a PIN never appears in any sentence
     * this produces — including the validation ones, which name the field and its shape and stop
     * there — and the field is cleared before the request goes out, so the state this screen holds
     * while it waits contains no credential.
     */
    fun linkProfile() {
        val account = _uiState.value.account
        if (account.isLinking) return
        // The card's own precondition, said in the dialog rather than in the card's message slot:
        // a profile is a row on a catalog, and with no address there is no catalog to write to.
        if (_uiState.value.effectiveServerUrl.isBlank()) {
            _uiState.update {
                it.copy(
                    account = it.account.copy(
                        linkMessage = refusalSentence(Refusal.NO_SERVER),
                        linkMessageIsError = true,
                    ),
                )
            }
            return
        }
        val error = DeviceTrial.nameError(account.linkName)
            ?: DeviceTrial.phoneError(account.linkPhone)
            ?: DeviceTrial.pinError(account.linkPin)
        if (error != null) {
            _uiState.update {
                it.copy(
                    account = it.account.copy(linkMessage = error, linkMessageIsError = true),
                )
            }
            return
        }
        val name = account.linkName.trim()
        val phone = account.linkPhone.trim()
        val pin = account.linkPin
        _uiState.update {
            it.copy(
                account = it.account.copy(
                    isLinking = true,
                    linkPin = "",
                    linkMessage = null,
                    linkMessageIsError = false,
                ),
            )
        }
        viewModelScope.launch {
            try {
            when (val outcome = syncAccountRepository.linkProfile(name, phone, pin)) {
                is ProfileLinkFiled.Linked -> _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isLinking = false,
                            showLinkForm = false,
                            linkName = "",
                            linkPhone = "",
                            linkPin = "",
                            linkMessage = AccountCardCopy.linkSentence(outcome.bonusDayGranted),
                            linkMessageIsError = false,
                        ),
                    )
                }
                is ProfileLinkFiled.Refused -> _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isLinking = false,
                            linkMessage = AccountCardCopy.linkRefusalSentence(outcome.reason),
                            linkMessageIsError = true,
                        ),
                    )
                }
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isLinking = false,
                            linkMessage = AccountCardCopy.linkRefusalSentence(LinkRefusal.OFFLINE),
                            linkMessageIsError = true,
                        ),
                    )
                }
            }
        }
    }

    // ── Contact us ───────────────────────────────────────────────────────

    fun openContactForm() {
        _uiState.update {
            it.copy(contact = it.contact.copy(showForm = true, message = null, messageIsError = false))
        }
    }

    fun closeContactForm() {
        _uiState.update { it.copy(contact = it.contact.copy(showForm = false)) }
    }

    /**
     * The automatic sync on opening the account card (A5): the manual
     * "Sync now" button is gone, so a viewer who opens Settings already
     * signed in gets their list brought up to date without hunting for a
     * button. Quiet on failure — a sync that cannot finish leaves the
     * saved list on the device, and the next open tries again; only a
     * finished sync says so, in the card's message slot.
     */
    private fun syncOnOpen() {
        viewModelScope.launch {
            val report = try {
                syncAccountRepository.syncNow()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            if (!report.completed || syncAccountRepository.isPaused) return@launch
            if (!_uiState.value.account.signedIn) return@launch
            _uiState.update {
                it.copy(
                    account = it.account.copy(
                        lastReport = report,
                        message = syncSentence(report, paused = false, signedIn = true),
                        messageIsError = false,
                    ),
                )
            }
        }
    }

    /** Sign out, revoking the code on the catalog too. Local rows and keeps are untouched. */
    fun signOut() {
        if (_uiState.value.account.isBusy) return
        _uiState.update { it.copy(account = it.account.copy(isBusy = true, message = null)) }
        viewModelScope.launch {
            try {
                syncAccountRepository.signOut()
                // A label goes with the account it described: sign-out is this device saying "not
                // yours any more", and the next person to open this card must not inherit a number.
                // (signOutLocally clears the store too; this also resets the field's edit state.)
                persistAccountLabel(null)
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isBusy = false,
                            signedIn = false,
                            revealedKey = null,
                            keyHint = "",
                            quickInput = "",
                            lastReport = null,
                            showLinkForm = false,
                            linkName = "",
                            linkPhone = "",
                            linkPin = "",
                            isLinking = false,
                            linkMessage = null,
                            message = "Signed out. The saved list and every kept file stayed on this device.",
                            messageIsError = false,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isBusy = false,
                            message = "Couldn't sign out just now — try again.",
                            messageIsError = true,
                        ),
                    )
                }
            }
        }
    }

    /** Shared shape of the two key-minting calls: busy, then one honest sentence either way. */
    private fun accountAction(block: suspend () -> AccountMutation) {
        if (_uiState.value.account.isBusy) return
        _uiState.update { it.copy(account = it.account.copy(isBusy = true, message = null)) }
        viewModelScope.launch {
            try {
                when (val outcome = block()) {
                    is AccountMutation.SignedIn -> _uiState.update {
                        it.copy(
                            account = it.account.copy(
                                isBusy = false,
                                signedIn = true,
                                revealedKey = outcome.revealedKey,
                                quickInput = "",
                                message = if (outcome.revealedKey != null) {
                                    revealWarning(_uiState.value.effectiveServerUrl)
                                } else {
                                    "Signed in on this device."
                                },
                                messageIsError = false,
                            ),
                        )
                    }
                    is AccountMutation.Refused -> _uiState.update {
                        it.copy(
                            account = it.account.copy(
                                isBusy = false,
                                message = refusalSentence(outcome.reason),
                                messageIsError = true,
                            ),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A thrown store/network fault must not leave the card
                // busy forever with every button disabled.
                _uiState.update {
                    it.copy(
                        account = it.account.copy(
                            isBusy = false,
                            message = refusalSentence(Refusal.OFFLINE),
                            messageIsError = true,
                        ),
                    )
                }
            }
        }
    }

    companion object {
        /**
         * The one sentence the app says about a code it just minted. Honest about the two things
         * a viewer can actually be harmed by: it is shown once, and the transport is whatever
         * the catalog they chose speaks — the shipped default is HTTPS, a catalog the viewer
         * points at over plain HTTP still sends the code where anyone on the network can read
         * it, and the plain-HTTP fallback never gets the code at all (account traffic refuses
         * rather than travelling over plain HTTP, H-4, 2026-11-24) — so the copy never claims a
         * protection the transport does not provide, and never claims an exposure that no
         * longer exists. [revealWarning] picks the sentence for the catalog in use;
         * [REVEAL_WARNING] is the plain-HTTP variant, [REVEAL_WARNING_FALLBACK] the
         * fallback variant.
         */
        const val REVEAL_WARNING =
            "This is the only time the account code is shown. Write it down now: anyone on " +
                "this network could read it, and anyone who reads it can open your list. " +
                "Losing it means starting a new list."

        const val REVEAL_WARNING_FALLBACK =
            "This is the only time the account code is shown. Write it down now: anyone who reads it can " +
                "open your list. Losing it means starting a new list. This connection is not secure, so " +
                "account sync is off here and the code is never sent over this connection."

        const val REVEAL_WARNING_SECURED =
            "This is the only time the account code is shown. Write it down now: anyone who reads it can " +
                "open your list. Losing it means starting a new list."

        /** The reveal warning for the catalog in use: the secured sentence over HTTPS, the
         * fallback sentence on the plain-HTTP fallback (sync is off there), the plain-HTTP
         * sentence for any other plain-HTTP catalog. */
        fun revealWarning(serverUrl: String): String {
            val url = serverUrl.trim()
            return when {
                url.startsWith("https", ignoreCase = true) -> REVEAL_WARNING_SECURED
                isFallbackCleartextUrl(url) -> REVEAL_WARNING_FALLBACK
                else -> REVEAL_WARNING
            }
        }
    }
}

/** Our own sentence for a refusal. The catalog's `detail` text is never shown, by design. */
internal fun refusalSentence(reason: Refusal): String = when (reason) {
    Refusal.NO_SERVER -> "Sign-in isn't available right now — try again later."
    Refusal.WEAK_KEY -> "Enter the 16-character account code from the other device. A mobile number is not a code."
    Refusal.REJECTED -> "That code wasn't recognised. Nothing was changed on this device."
    Refusal.THROTTLED -> "Saving to account is paused — restart app."
    Refusal.OFFLINE -> "Couldn't connect. Nothing was changed on this device."
    Refusal.SIGNED_OUT -> "That code is no longer valid here, so this device is signed out."
}

/**
 * Every sentence the trial and profile-link surfaces show, in one file, because these are the
 * words a viewer acts on and the words this repository can be audited against.
 *
 * Four rules they all obey, and the reason each one is a rule rather than a style:
 *  - **no security claim.** A catalog the viewer points at over plain HTTP has no TLS, so the
 *    PIN and the phone cross the wire where anyone on the network can read them — except on
 *    the plain-HTTP fallback, where the account calls refuse rather than cross over plain HTTP
 *    (H-4, 2026-11-24) and nothing is sent at all — the shipped default is HTTPS, and the
 *    transport warning says which one is in use. Nothing here may say secure, encrypted,
 *    private, or "only you" about a plain-HTTP catalog;
 *  - **no lock claim.** The trial is opened by a device id this app makes up about itself
 *    (`accounts.py:240`: "client-reported … spoofable on a rooted phone"), so it is a gate, and no
 *    copy may call it verified, locked to a device, or proof of who somebody is;
 *  - **no invented entitlement.** The days come from the catalog's answer and the +1 comes from its
 *    `bonus_granted`, never from arithmetic this app did to a local clock;
 *  - **the account is named plainly.** The form says this is for the viewer's account in
 *    this app, without naming internal connection details to a normal user.
 */
object AccountCardCopy {

    /** The line under the account heading while a trial has days left. */
    internal fun trialActive(daysLeft: Int): String =
        "Free Premium days are running on this account — " +
            if (daysLeft == 1) "1 day left." else "$daysLeft days left."

    /** The same line once the ledger says the trial is over. Names nothing that stops working. */
    internal const val TRIAL_ENDED = "The free days on this install have run out."

    /** What the trial actually is, said before a viewer could mistake it for protection. */
    internal const val TRIAL_HONESTY =
        "These free days are counted per phone, not per person. They only limit repeat free " +
            "trials — they don't lock your phone, and they don't prove who you are."

    internal const val LINK_TITLE = "Link a phone number and a 4-digit PIN"
    internal const val LINK_BONUS = "+1 free Premium day, once per account"

    internal const val LINK_BUTTON = "Link and claim the day"

    /**
     * The transport warning. It is the sentence the whole modal exists to earn the right to show,
     * and it states what is true about the catalog in use rather than what a TLS deployment would
     * be: the plain-HTTP sentence only when the catalog actually speaks plain HTTP — and the
     * fallback sentence on the plain-HTTP fallback, where nothing typed is sent at all (H-4,
     * 2026-11-24). [linkTransportWarning] picks the sentence for the catalog in use;
     * [LINK_TRANSPORT_WARNING] is the plain-HTTP variant, [LINK_TRANSPORT_WARNING_FALLBACK]
     * the fallback variant.
     */
    internal const val LINK_TRANSPORT_WARNING =
        "Anyone on this network could read what you type here, so don't use a PIN you use " +
            "anywhere else."

    internal const val LINK_TRANSPORT_WARNING_FALLBACK =
        "Nothing you type here is sent on this connection — account features are off here. " +
            "Don't use a PIN you use anywhere else."

    internal const val LINK_TRANSPORT_WARNING_SECURED =
        "Don't use a PIN you use anywhere else."

    /** The transport warning for the catalog in use: secured over HTTPS, fallback on the
     * plain-HTTP fallback, plain-HTTP for any other plain-HTTP catalog. */
    internal fun linkTransportWarning(serverUrl: String): String {
        val url = serverUrl.trim()
        return when {
            url.startsWith("https", ignoreCase = true) -> LINK_TRANSPORT_WARNING_SECURED
            isFallbackCleartextUrl(url) -> LINK_TRANSPORT_WARNING_FALLBACK
            else -> LINK_TRANSPORT_WARNING
        }
    }

    /**
     * What the number is worth, in the same words the card above uses. This sentence used to say a
     * number was worth a key, because at the time it was: `q1-identity-fix` deleted that
     * derivation, and a card that still advertised it would send a reader hunting for a feature this
     * build does not have. See `tooling/PhoneCredentialGuardTest`.
     */
    internal const val LINK_PIN_MEANING =
        "The phone number is not a password and the PIN is not a second one. This app cannot turn a " +
            "number into an account code, so linking adds nothing to how well your list is protected: the account " +
            "code is the whole account. The PIN only lets you edit this profile later."

    internal const val LINK_ONCE_PER_ACCOUNT =
        "The extra day is granted once per account. Linking again, or fixing a typo, changes the " +
            "profile and adds nothing — so a second tap is safe and gets you nothing."

    /** Plain account scope, with no internal connection details. */
    internal const val LINK_WHICH_SERVER =
        "This is for your account in this app."

    internal const val LINK_NAME_LABEL = "A name for this account"
    internal const val LINK_PHONE_LABEL = "Phone number"
    internal const val LINK_PIN_LABEL = "4 to 8 digit PIN"

    /** After a send. The two answers are different claims and are never merged into one. */
    internal fun linkSentence(bonusGranted: Boolean): String = if (bonusGranted) {
        "Linked. One free day was added to this account."
    } else {
        "Saved. No free day was added — this account already used its one."
    }

    internal fun linkRefusalSentence(reason: LinkRefusal): String = when (reason) {
        LinkRefusal.NOT_SIGNED_IN ->
            "This device is not signed in, so there is no account to link a profile to."
        LinkRefusal.WRONG_PIN ->
            "That PIN does not match the one on file, so the profile was not changed. Your account " +
                "code still works and you are still signed in."
        LinkRefusal.DEAD_KEY ->
            "Your account code is no longer valid, so this device is signed out here. " +
                "Nothing was linked."
        LinkRefusal.THROTTLED ->
            "Saving to account is paused — restart app, so the account was not saved."
        LinkRefusal.BAD_INPUT ->
            "That name, number or PIN can't be saved. Nothing was changed."
        LinkRefusal.OFFLINE ->
            "Couldn't connect, so nothing was linked. A number and PIN that were " +
                "already saved stay saved."
    }
}

/**
 * What one sync pass says about itself. The success line names no counts: a sync that finished
 * says only that the saved list is up to date on this device. The two follow-ups name titles,
 * never rows — a title from the other device that arrived, and a title from the other device
 * that has not arrived here yet — because the account payload carries no displayable metadata
 * beyond the titles themselves.
 */
internal fun syncSentence(report: SyncReport, paused: Boolean, signedIn: Boolean = false): String = when {
    paused -> if (signedIn) {
        "Signed in, but saving to account is paused — restart app."
    } else {
        "Saving to account is paused — restart app."
    }
    !report.completed -> if (signedIn) {
        "Signed in on this device, but the first save did not finish. Nothing was lost: it will try again when you open this screen."
    } else {
        "Saving did not finish. Nothing was lost: your saved list is still on this phone."
    }
    else -> buildString {
        append("Your saved list is up to date on this phone.")
        if (report.favoritesPulled > 0) {
            append(" ${report.favoritesPulled} saved ${if (report.favoritesPulled == 1) "title" else "titles"} from your other device ${if (report.favoritesPulled == 1) "is" else "are"} now on this device too.")
        }
        if (report.favoritesUnknownHere > 0) {
            append(" Some saved titles from your other device aren't on this phone yet — open one to add it here.")
        }
        if (report.favoritesUnnamable > 0) {
            append(" Some titles you saved here can't move to your other devices yet.")
        }
    }
}

/**
 * The VIP Membership card's one-line summary, as a pure function so a test
 * can pin it. Session 114: the card used to say "Free plan" while the Account
 * card on the same screen said free VIP days were running — the two read two
 * different facts (a one-shot entitlement read vs the live trial countdown),
 * and the Membership line was the wrong one: a trial account IS a VIP account
 * on the server (vip_until = now + 3 days), so during the trial the viewer
 * is not on the free plan. The trial branch here is the backstop for the
 * window before the entitlement re-read lands; once it does, the VIP branch
 * says the same thing in its own words, and the two cards can never disagree.
 */
internal object MembershipCardCopy {

    /** One line: VIP, trial, payment pending, or the free plan — in that order. */
    fun summary(
        planIsVip: Boolean,
        planVipUntilMillis: Long?,
        planPaymentPending: Boolean,
        trialDays: Int?,
        freeQualityCap: String = "720p",
    ): String = when {
        planIsVip && (planVipUntilMillis ?: 0L) > 0L ->
            "VIP — confirmed through ${formatDate(planVipUntilMillis!!)}."
        planIsVip -> "VIP — active."
        planPaymentPending -> "Payment sent — we are checking it."
        (trialDays ?: 0) > 0 -> AccountCardCopy.trialActive(trialDays!!) +
            when (VipQualityGate.freeCapHeight(freeQualityCap)) {
                480 -> " 720p, 1080p and 4K play until the days end."
                1080 -> " 4K plays until the days end."
                else -> " 1080p and 4K play until the days end."
            }
        else -> "Free plan — video stays at " +
            "${VipQualityGate.freeCapHeight(freeQualityCap)}p."
    }

    private fun formatDate(epochMs: Long): String {
        val date = java.util.Date(epochMs)
        return java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(date)
    }
}
