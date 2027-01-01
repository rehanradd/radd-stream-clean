package com.raddstream.app.viewmodel

import com.raddstream.app.data.entitledNow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.downloads.DeviceDownloadsRepository
import com.raddstream.app.data.local.FavoritePost
import com.raddstream.app.data.local.SyncedProgressDao
import com.raddstream.app.data.local.WatchHistoryDao
import com.raddstream.app.data.local.WatchHistoryMerge
import com.raddstream.app.network.models.AccountEntitlement
import com.raddstream.app.network.models.Post
import com.raddstream.app.player.LanguageDefaults
import com.raddstream.app.repository.CacheRepository
import com.raddstream.app.repository.FavoritesRepository
import com.raddstream.app.sync.SyncAccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

/**
 * Everything the account screens show, in one state. Session 123: the app
 * had no profile and no dashboard. These screens read what the catalog
 * already publishes (`entitlement`, `account`) and write nothing. (The
 * coin balance, the streak, the ladder, the pass catalog and the ledger
 * history lived here until coins and daily check-in were removed
 * 2026-11-17.)
 */
data class AccountOverviewUiState(
    val isLoading: Boolean = false,
    val signedIn: Boolean = false,
    val loadError: String? = null,
    /** True when the server says this account holds a live membership. */
    val isVip: Boolean = false,
    /** The membership's end, on the server's clock (epoch seconds). */
    val vipUntil: Double = 0.0,
    /** When this account was created, on the server's clock — null when unread. */
    val createdAt: Double? = null,
    val lastSeenAt: Double? = null,
    /**
     * ST-4 (Dec 2026): the account label, as typed in Settings. It is a
     * device-local note ("shown on this device only… tell your own account
     * apart") — Profile is where it is shown, so the field finally has a
     * reader. Blank when no label was ever typed.
     */
    val accountLabel: String = "",
    /**
     * Free launch: the VIP upsell renders only while the operator's
     * quality gate is ON. The gate flag is the free-launch switch — gate
     * OFF means every viewer is premium. Defaults false (gate off, the
     * shipped default) so a build that has not heard from the panel yet
     * shows no paywall the operator never turned on.
     */
    val paywallVisible: Boolean = false,
    /**
     * Screenshot pass 2, issue 10 (30 Nov 2026): the Dashboard's My
     * List preview — the viewer's saved titles, newest first, as the
     * My List screen shows them ([myListDisplayPost]: suffix-stripped
     * titles). Empty until the first favorite lands; the Dashboard
     * renders its empty state from this, never from a second query.
     */
    val myList: List<Post> = emptyList(),
    /**
     * Screenshot pass 3, issue 10 (30 Nov 2026): the Library section's
     * counts. Downloads counts both download systems — the device-file
     * rows plus the engine keeps (the same two lists the Downloads
     * screen renders) — so the door's number matches the screen it
     * opens. History counts the rows the Watch History screen reads.
     * Both default 0, so the paywall tests keep rendering a fake state
     * without them.
     */
    val downloadsCount: Int = 0,
    val historyCount: Int = 0,
    /**
     * Audit Q13 (Dec 2026): the Dashboard's Continue Watching rail — the
     * same merged resume rows Home shows ([WatchHistoryMerge.merge] over
     * the local rows plus the server's newer positions, refused ids
     * filtered by [AdultPolicy]), as [ResumeTile]s. Empty until the first
     * play; the Dashboard renders no rail section at all then.
     */
    val continueWatching: List<ResumeTile> = emptyList(),
    /**
     * Audit Q13 (Dec 2026): the "hours watched" stat — the sum of the
     * recorded stop positions over the merged history rows
     * ([WatchHistoryMerge.mergeAll], finished titles included). It is the
     * best the recorded data can say: the position where viewing stopped
     * on each scope, added up. Seeks forward inflate it and re-watches of
     * one scope count once (the merge keeps the newest position per
     * scope), so it is an approximation, never a playback-time meter.
     */
    val watchedMs: Long = 0L,
    /** Effective Language/Subtitle/Quality summary for Profile Settings row. */
    val settingsSummary: String? = null,
)

/**
 * The state a sign-out leaves behind: every account fact cleared, every
 * device-local fact (saved list, downloads/history counts, continue
 * watching, the quality-gate flag) kept exactly as it was. Signing out
 * used to reset the whole state to defaults, which zeroed the My List
 * count and counts on the hub and flipped paywallVisible back to its
 * default true — resurrecting the VIP row while the gate was OFF —
 * because the collectors behind those fields only re-emit on change.
 * The label is kept here: the store owns it, and the explicit sign-out
 * paths clear it there (see SyncAccountRepository.signOutLocally), so
 * the label collector delivers the blank. Clearing it here too would
 * strand a guest's saved label with no re-emission to restore it.
 */
internal fun AccountOverviewUiState.signedOutState(): AccountOverviewUiState = copy(
    isLoading = false,
    signedIn = false,
    loadError = null,
    isVip = false,
    vipUntil = 0.0,
    createdAt = null,
    lastSeenAt = null,
)

/**
 * Audit (23 Dec 2026): the ViewModel starts LOADING, never as a guest.
 * The old default state (isLoading=false, signedIn=false) painted the
 * Guest card for a signed-in viewer until the signed-in flow emitted.
 * The signed-out collector clears this via [signedOutState]; a signed-in
 * viewer goes through [AccountViewModel.refresh]. Fake states in tests
 * keep the plain default, so goldens are unchanged.
 */
internal val accountOverviewInitialState = AccountOverviewUiState(isLoading = true)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val syncAccountRepository: SyncAccountRepository,
    private val settingsRepository: ServerSettingsRepository,
    private val favoritesRepository: FavoritesRepository,
    private val deviceDownloadsRepository: DeviceDownloadsRepository,
    private val cacheRepository: CacheRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val syncedProgressDao: SyncedProgressDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(accountOverviewInitialState)
    val uiState = _uiState.asStateFlow()

    init {
        // Free launch: the quality-gate flag is the free-launch switch.
        // Gate OFF hides the paywall surfaces on the account screens.
        viewModelScope.launch {
            settingsRepository.qualityGateEnabled.catch { }.collect { enabled ->
                _uiState.update { it.copy(paywallVisible = enabled) }
            }
        }
        // ST-4 (Dec 2026): the label rides the same store Settings writes
        // — Profile is its reader, so the two can never disagree.
        viewModelScope.launch {
            combine(
                settingsRepository.userRegion,
                settingsRepository.preferredAudioLanguage,
                settingsRepository.preferredSubtitleLanguage,
                settingsRepository.defaultQuality,
            ) { region, audio, subtitle, quality ->
                profileSettingsSummary(
                    audio = LanguageDefaults.effectiveAudioLanguage(audio, region),
                    subtitle = LanguageDefaults.effectiveSubtitleLanguage(subtitle, region),
                    quality = quality,
                )
            }.catch { }.collect { summary ->
                _uiState.update { it.copy(settingsSummary = summary) }
            }
        }
        viewModelScope.launch {
            settingsRepository.accountLabel.catch { }.collect { label ->
                _uiState.update { it.copy(accountLabel = label.orEmpty()) }
            }
        }
        // Screenshot pass 2, issue 10 (30 Nov 2026): the Dashboard's My
        // List preview rides the same flows My List itself reads — the
        // saved rows plus the refused-ids ledger — through the same
        // listing rule ([AdultPolicy.listableRows]), so a row the list
        // hides never surfaces on the Dashboard either. The rows are
        // display-mapped exactly as My List maps them, so a title reads
        // the same in both places.
        viewModelScope.launch {
            combine(
                favoritesRepository.getAllFavorites(),
                favoritesRepository.observeRefusedIds(),
            ) { favorites, refused ->
                AdultPolicy.listableRows(
                    rows = favorites,
                    flagOf = FavoritePost::is18Plus,
                    refusedOf = { it.id in refused },
                ).map(::myListDisplayPost)
            }.catch { }.collect { posts ->
                _uiState.update { it.copy(myList = posts) }
            }
        }
        // Screenshot pass 3, issue 10 (30 Nov 2026): the Library
        // section's counts ride the same flows the destination screens
        // read — the device downloads, the engine keeps (already
        // DELETED-filtered by [CacheRepository.tasksFlow]), and the
        // watch history (the same limit the history screen reads, so
        // the door's number matches the screen it opens). The two
        // download systems add: the Downloads screen renders both lists
        // under one roof, so the count must too.
        viewModelScope.launch {
            combine(
                deviceDownloadsRepository.downloads,
                cacheRepository.tasksFlow(),
                watchHistoryDao.observeRecent(WatchHistoryMerge.HISTORY_LIMIT * 2),
                syncedProgressDao.observeRecent(WatchHistoryMerge.HISTORY_LIMIT * 2),
                favoritesRepository.observeRefusedIds(),
            ) { downloads, keeps, history, synced, refused ->
                // Audit Q13 (Dec 2026): the Dashboard's Continue Watching
                // rail and "hours watched" ride this same combine — the
                // merge is Home's exact one (local rows plus the server's
                // newer positions, resumable only, newest first), and the
                // refused-ids filter is the same AdultPolicy gate, so the
                // Dashboard never shows a row Home would hide. The hours
                // sum runs over mergeAll (finished titles included) — see
                // the watchedMs KDoc for what the number is and is not.
                val resumeTiles = AdultPolicy.listableRows(
                    rows = WatchHistoryMerge.merge(history, synced),
                    flagOf = { null },
                    refusedOf = { it.postId in refused },
                ).mapNotNull { ResumeTile.of(it) }
                val watched = WatchHistoryMerge.mergeAll(history, synced).sumOf { it.positionMs }
                DashboardCounts(
                    // Count the rows the Downloads screen renders:
                    // preview keeps seeded by playback are not
                    // downloads (they inflated this to "9 Downloaded"
                    // after merely playing titles).
                    downloadsCount = downloads.size +
                        keeps.count(::shouldShowKeepRow),
                    // 3677: the door count must match the screen it opens —
                    // merged local+synced, refused-filtered, exactly as
                    // WatchHistoryViewModel builds its rows. Raw local
                    // history.size under/over-counted synced-only rows
                    // and refused rows the screen hides.
                    historyCount = AdultPolicy.listableRows(
                        rows = WatchHistoryMerge.mergeAll(history, synced),
                        flagOf = { null },
                        refusedOf = { it.postId in refused },
                    ).size,
                    continueWatching = resumeTiles,
                    watchedMs = watched,
                )
            }
                // 1-23: a corrupt Room DB throws on the first query — a
                // torn file must zero the counts, never crash the launch.
                .catch {
                    emit(
                        DashboardCounts(
                            downloadsCount = 0,
                            historyCount = 0,
                            continueWatching = emptyList(),
                            watchedMs = 0L,
                        ),
                    )
                }
                .collect { counts ->
                    _uiState.update {
                        it.copy(
                            downloadsCount = counts.downloadsCount,
                            historyCount = counts.historyCount,
                            continueWatching = counts.continueWatching,
                            watchedMs = counts.watchedMs,
                        )
                    }
                }
        }
        viewModelScope.launch {
            var wasSignedIn: Boolean? = null
            syncAccountRepository.signedIn.catch { }.collect { signedIn ->
                val previous = wasSignedIn
                wasSignedIn = signedIn
                if (!signedIn) {
                    // Any sign-out — tapped here, tapped in Settings, or
                    // forced by the server refusing the key — clears the
                    // account facts and keeps the device-local ones.
                    refreshGeneration++
                    _uiState.update { it.signedOutState() }
                } else {
                    if (previous == false) {
                        // A different account just signed in: the previous
                        // account's VIP/dates must not paint while the
                        // fresh read is in flight.
                        _uiState.update {
                            it.copy(
                                signedIn = true,
                                isVip = false,
                                vipUntil = 0.0,
                                createdAt = null,
                                lastSeenAt = null,
                                loadError = null,
                            )
                        }
                    } else {
                        _uiState.update { it.copy(signedIn = true) }
                    }
                    refresh()
                }
            }
        }
    }

    /** Monotonic refresh stamp: only the newest read may land. */
    private var refreshGeneration = 0
    private var signOutInFlight = false

    /** One read of everything the account screens show. A failure leaves the last good values standing and says so, never zeroes them. */
    fun refresh() {
        val generation = ++refreshGeneration
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            try {
                val entitlement: AccountEntitlement? = syncAccountRepository.refreshEntitlement()
                val info = syncAccountRepository.loadAccountInfo()
                if (generation != refreshGeneration) return@launch
                _uiState.update {
                    when {
                        // Signed out while the read was in flight: its
                        // answer describes an account this device no
                        // longer holds, so it lands nowhere.
                        !it.signedIn -> it.copy(isLoading = false, loadError = null)
                        // Both reads came back empty for a signed-in
                        // device: the repository swallows transport
                        // failures into nulls, so this IS the failure —
                        // say so instead of silently keeping stale values
                        // with no notice.
                        entitlement == null && info == null -> it.copy(
                            isLoading = false,
                            loadError = "Couldn't connect — showing your saved details.",
                        )
                        else -> it.copy(
                            isLoading = false,
                            isVip = if (entitlement != null) entitlement.entitledNow() else it.isVip,
                            vipUntil = entitlement?.vipUntil ?: it.vipUntil,
                            createdAt = info?.createdAt ?: it.createdAt,
                            lastSeenAt = info?.lastSeenAt ?: it.lastSeenAt,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation != refreshGeneration) return@launch
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = if (it.signedIn) {
                            "Couldn't connect — showing your saved details."
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    /** Sign out on this device: the code is dropped locally and the catalog is told to revoke it. */
    fun signOut() {
        if (signOutInFlight || !_uiState.value.signedIn) return
        signOutInFlight = true
        refreshGeneration++
        viewModelScope.launch {
            try {
                syncAccountRepository.signOut()
                _uiState.update { it.signedOutState().copy(accountLabel = "") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        loadError = "Couldn't sign out just now — try again.",
                    )
                }
            } finally {
                signOutInFlight = false
            }
        }
    }
}

/**
 * Audit Q13 (Dec 2026): what the Dashboard's library combine produces in
 * one emission — the two door counts plus the Continue Watching tiles and
 * the watched-time sum, so the state update stays one copy.
 */
private data class DashboardCounts(
    val downloadsCount: Int,
    val historyCount: Int,
    val continueWatching: List<ResumeTile>,
    val watchedMs: Long,
)


/** Pure Profile summary: effective values, same words as Settings. */
internal fun profileSettingsSummary(audio: String?, subtitle: String?, quality: String?): String {
    val audioRaw = audio?.trim()?.takeIf { it.isNotEmpty() }
    val audioLabel = audioRaw?.let {
        com.raddstream.app.network.models.WireText.languageDisplayName(it) ?: it
    } ?: "Player default"
    val subtitleLabel = when (val s = subtitle?.trim()?.takeIf { it.isNotEmpty() }) {
        null -> "Subs off"
        else -> if (s.equals("Off", true)) "Subs off" else {
            val name = com.raddstream.app.network.models.WireText.languageDisplayName(s) ?: s
            "$name subs"
        }
    }
    val qualityLabel = when (val q = quality?.trim()?.lowercase()) {
        "480p", "720p", "1080p" -> q
        "2160p" -> "4K"
        else -> "Auto"
    }
    return "$audioLabel · $subtitleLabel · $qualityLabel"
}
