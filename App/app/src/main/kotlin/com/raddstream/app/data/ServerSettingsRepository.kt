package com.raddstream.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.raddstream.app.brand.Brand
import com.raddstream.app.data.probe.ProbeConfig
import com.raddstream.app.data.probe.ProbeFrequency
import com.raddstream.app.data.probe.ProbeSettingsSource
import com.raddstream.app.network.models.AccountEntitlement
import com.raddstream.app.network.models.PanelDisclaimer
import com.raddstream.app.network.models.PanelTheme
import com.raddstream.app.player.SubtitleColor
import com.raddstream.app.player.SubtitleEdge
import com.raddstream.app.player.SubtitleFont
import com.raddstream.app.player.SubtitleUiSettings
import com.raddstream.app.player.audio.EqState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// 1-22 (Dec 2026): a torn settings file resets to defaults instead of
// killing the app on launch. Build 2661 crashed on EVERY launch after the
// first local-file playback — splash, then "Radd keeps stopping" — because
// a hard kill at player exit, plausibly mid-write, tore this file, and the
// three MainActivity collects had no guard. The handler replaces a corrupt
// file with empty preferences, so every reader sees the fresh-install
// defaults instead of a CorruptionException. No migration, no schema change.
// (The logcat was never captured — Revyl has no terminal/adb — so this
// pins the investigator's hypothesis, which fits every observed fact, not
// a log-confirmed stack.)
// The handler is a named value (not an inline lambda) so
// ServerSettingsCorruptionTest can pin it: the test builds a fresh
// DataStore over a corrupted scratch file with exactly this handler.
internal val settingsCorruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }

/**
 * One boolean preference as a flow that emits only on a real change.
 * DataStore re-emits the whole map on every edit — including edits to
 * unrelated keys — so a plain `map` reports the same value again and
 * again, and any collector that rebuilds work per emission (the Browse
 * and Search Pagers ride [ServerSettingsRepository.kidsModeActive])
 * rebuilds it for nothing. Internal so a test can pin the suppression
 * without the process-wide settings store.
 */
internal fun Flow<Preferences>.distinctBoolean(
    key: Preferences.Key<Boolean>,
    default: Boolean,
): Flow<Boolean> = map { preferences -> preferences[key] ?: default }
    .distinctUntilChanged()

// Perf (30 Dec 2026): the same rule for every settings flow the
// Detail screen collects (qualityGateEnabled, freeQualityCap,
// dataSaver, panelControl, userRegion, …) — each ends in
// distinctUntilChanged(), so one unrelated DataStore edit no
// longer re-emits the same value into ~5 Detail collectors and
// rebuilds the whole page ~5x. Only a real change emits.

private val Context.serverSettingsDataStore by preferencesDataStore(
    name = "radd_stream_settings",
    corruptionHandler = settingsCorruptionHandler,
)

@Singleton
class ServerSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : ProbeSettingsSource {
    private val dataStore: DataStore<Preferences> = context.serverSettingsDataStore

    /**
     * The Keystore key the sync key is encrypted with, loaded once per
     * process. Null below API 23 or when the Keystore refuses — the sync
     * key is then stored in plaintext and the limitation is documented on
     * the card that creates it, rather than failing a sign-in over storage.
     */
    private val syncKeyKey by lazy { SyncKeyCrypto.loadOrCreateKey(context) }

    /** App-lifetime scope for the one fire-and-forget write this class does: the
     * legacy-plaintext migration (see [syncKey]). */
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashRecorder.coroutineExceptionHandler("server-settings"))
    private val legacyMigrationStarted = AtomicBoolean(false)

    /**
     * The server this install talks to: the person's own choice if they made one,
     * otherwise the address the brand file ships. Returning the brand default here — rather
     * than special-casing "no saved value" in every caller — is what makes a fresh install
     * open on real content instead of on a setup form; an unbranded build still yields null
     * and the app still opens on Setup.
     */
    val serverUrl: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[SERVER_URL_KEY]?.takeIf { it.isNotBlank() }
            ?: Brand.defaultServerUrl.takeIf { it.isNotBlank() }
    }

    /**
     * Whether this install ever chose a server: a saved key, as opposed to the address
     * the brand file ships. The [serverUrl] flow returns the shipped default when
     * nothing is saved, so a caller that needs to know "fresh install, never
     * connected" cannot read it off that flow — it asks here. A fresh install's
     * silent connect (see StartupRouting) runs exactly once, on this answer.
     */
    val hasSavedServerUrl: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[SERVER_URL_KEY] != null
    }

    suspend fun saveServerUrl(url: String) {
        dataStore.edit { preferences ->
            // Home cache carries no server fingerprint of its own,
            // and discovery (not only the manual switch) rewrites
            // the server here: a real change must drop the old
            // server's last-good Home in the same edit, or it
            // paints on the new server — offline, forever.
            val old = preferences[SERVER_URL_KEY]
                ?.trim()?.trimEnd('/')
            if (!old.isNullOrBlank() &&
                old != url.trim().trimEnd('/')
            ) {
                preferences.remove(HOME_CACHE_JSON_KEY)
            }
            preferences[SERVER_URL_KEY] = url
        }
    }

    /**
     * The user's audio level, 0..2 where 1.0 is untouched. Persisted because it is a
     * preference, not a gesture: a viewer who mixes their device once should not have to
     * mix it again after every episode. [DEFAULT_AUDIO_BOOST] is the anchor, so a fresh
     * install changes nothing on its own.
     */
    val audioBoostLevel: Flow<Float> = dataStore.safeData().map { preferences ->
        preferences[AUDIO_BOOST_LEVEL_KEY] ?: DEFAULT_AUDIO_BOOST
    }

    suspend fun saveAudioBoostLevel(level: Float) {
        val safe = if (level.isFinite()) level.coerceIn(0f, MAX_AUDIO_BOOST) else DEFAULT_AUDIO_BOOST
        dataStore.edit { preferences -> preferences[AUDIO_BOOST_LEVEL_KEY] = safe }
    }

    /**
     * The equalizer state (MX idea #8), stored as one string
     * (`EqState.serialize`: `on|off:preset:g1,g2,g3,g4,g5`). Persisted
     * because it is a preference, not a gesture — the same reason the
     * audio level is: a viewer who mixes once should not have to mix
     * again after every episode. A value no parser understands reads back
     * as [EqState.DEFAULT] (see [EqState.parse]), never as a crash.
     */
    val eqState: Flow<EqState> = dataStore.safeData().map { preferences ->
        EqState.parse(preferences[EQ_STATE_KEY])
    }

    suspend fun saveEqState(state: EqState) {
        dataStore.edit { preferences -> preferences[EQ_STATE_KEY] = state.serialize() }
    }

    /**
     * Preferred audio language as the user spelled it (BCP-47 tag or an English name);
     * null means "never set" — the region's default applies (see
     * [com.raddstream.app.player.LanguageDefaults]), so a Hindi viewer is never left to
     * the player's device-locale guess. The literal "Player default" is the explicit
     * "leave it to the player" pick, stored as a word so it is never mistaken for never-set.
     */
    val preferredAudioLanguage: Flow<String?> = dataStore.safeData().map { preferences ->
        // 3960 panel consumption: user pick wins; panel
        // default_audio_language is the never-set default.
        preferences[PREFERRED_AUDIO_LANGUAGE_KEY]
            ?: preferences[PANEL_DEFAULT_AUDIO_KEY]?.takeIf { it.isNotBlank() }
    }

    suspend fun savePreferredAudioLanguage(language: String?) {
        val clean = language?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { preferences ->
            if (clean == null) preferences.remove(PREFERRED_AUDIO_LANGUAGE_KEY)
            else preferences[PREFERRED_AUDIO_LANGUAGE_KEY] = clean
        }
    }

    /**
     * The viewer's regional-dub preference: [UserRegion.DESI_DUBS] (the default for this
     * catalog's audience), [UserRegion.EAST_ASIAN] or [UserRegion.INTERNATIONAL].
     *
     * It changes what the release selector leads with, not what the app will play: a
     * `desi_dubs` viewer sees Hindi/Urdu/dual-audio prints first, while every other region
     * keeps the server's quality ordering. An unreadable stored value is [UserRegion.DEFAULT].
     */
    val userRegion: Flow<String> = dataStore.safeData().map { preferences ->
        if (preferences[REGION_RECORDED_KEY] == true) {
            UserRegion.normalize(preferences[USER_REGION_KEY])
        } else {
            // Never chose: panel default_region is the default, user pick wins after.
            UserRegion.normalize(preferences[PANEL_DEFAULT_REGION_KEY] ?: preferences[USER_REGION_KEY])
        }
    }.distinctUntilChanged()

    /**
     * Whether the viewer has actually been asked. [userRegion] always answers something
     * ([UserRegion.DEFAULT] for a viewer who never chose), so first-run routing cannot tell
     * "the default" from "nobody answered" without this.
     */
    val regionChoiceRecorded: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[REGION_RECORDED_KEY] == true
    }

    /**
     * The onboarding answer as ONE write: the region, the two language defaults it implies,
     * and the record that the question was asked.
     *
     * One `edit` matters here — four separate writes would let a process death between them
     * leave a viewer tagged `desi_dubs` while the player still prefers English, which is a
     * state no card on that screen described. A null language removes the preference rather
     * than storing a word for it, matching what Settings does when it picks its own default.
     */
    suspend fun saveRegionChoice(region: String, audioLanguage: String?, subtitleLanguage: String?) {
        val cleanAudio = audioLanguage?.trim()?.takeIf { it.isNotEmpty() }
        val cleanSubtitle = subtitleLanguage?.trim()?.takeIf { it.isNotEmpty() && it != SUBTITLE_OFF }
        dataStore.edit { preferences ->
            preferences[USER_REGION_KEY] = UserRegion.normalize(region)
            if (cleanAudio == null) preferences.remove(PREFERRED_AUDIO_LANGUAGE_KEY)
            else preferences[PREFERRED_AUDIO_LANGUAGE_KEY] = cleanAudio
            if (cleanSubtitle == null) preferences.remove(PREFERRED_SUBTITLE_LANGUAGE_KEY)
            else preferences[PREFERRED_SUBTITLE_LANGUAGE_KEY] = cleanSubtitle
            preferences[REGION_RECORDED_KEY] = true
        }
    }

    /**
     * The one opt-in that exposes anything: whether kept files may be read over the local network.
     * Persisted because it is a standing decision, not a session gesture — a viewer who turns it on
     * for an evening expects it still on until they turn it off, and the [com.raddstream.app.share.LanShareRunner]
     * reacts to this exact flow. Default is deliberately OFF: nothing binds a socket until the user
     * says so.
     */
    val lanShareEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[LAN_SHARE_ENABLED_KEY] ?: false
    }

    suspend fun saveLanShareEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[LAN_SHARE_ENABLED_KEY] = enabled }
    }

    /**
     * The queries this install has searched, newest first, capped at
     * [SEARCH_RECENTS_MAX]. Persisted because a recents rail that empties on every restart
     * is not a history — it is a list of what this process happened to type. Stored as one
     * separator-joined string rather than a string set: recency is the whole point, and a
     * `Set` cannot preserve it.
     */
    val searchRecents: Flow<List<String>> = dataStore.safeData().map { preferences ->
        decodeSearchRecents(preferences[SEARCH_RECENTS_KEY])
    }

    suspend fun saveSearchRecents(recents: List<String>) {
        val normalized = normalizeSearchRecents(recents)
        dataStore.edit { preferences ->
            if (normalized.isEmpty()) preferences.remove(SEARCH_RECENTS_KEY)
            else preferences[SEARCH_RECENTS_KEY] = normalized.joinToString(SEARCH_RECENTS_SEPARATOR)
        }
    }

    /**
     * SE-2 (round 2): the filter combinations this install kept, oldest
     * first. Persisted because a saved filter that empties on every restart
     * is not a kept filter. Stored as one separator-joined string of
     * encoded filters (see SavedSearchFilter in the search ViewModel):
     * one encoded filter per entry, joined by U+001F — the same separator
     * the recents use, and safe here because an encoded filter never
     * contains it (its field separator is U+001E). The ViewModel owns the
     * cap ([MaxSavedFilters]) and the encode/decode; this store keeps
     * exactly what it is given, and an empty list clears the key.
     */
    val savedSearchFilters: Flow<List<String>> = dataStore.safeData().map { preferences ->
        preferences[SAVED_SEARCH_FILTERS_KEY]
            ?.split(SAVED_SEARCH_FILTERS_SEPARATOR)
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
    }

    suspend fun saveSavedSearchFilters(encoded: List<String>) {
        val cleaned = encoded.filter { it.isNotEmpty() }.distinct()
        dataStore.edit { preferences ->
            if (cleaned.isEmpty()) preferences.remove(SAVED_SEARCH_FILTERS_KEY)
            else preferences[SAVED_SEARCH_FILTERS_KEY] = cleaned.joinToString(SAVED_SEARCH_FILTERS_SEPARATOR)
        }
    }

    /**
     * The sync account's key, or null when this install is signed out — which is the
     * default and stays the default until the viewer presses the button.
     *
     * The key lives in this app's own private DataStore file and nowhere else: not in a
     * database that gets exported, not in a share, never in a log — and since the
     * security release, not in plaintext either. What is stored is
     * `SyncKeyCrypto`-encrypted with a Keystore-held key (API 23+); a stored value
     * the key cannot open is read as null, never as a crash, so a lost Keystore key
     * signs the install out instead of failing it. The value crosses the network as
     * a Bearer header over HTTPS to the shipped default, in the clear to a server the
     * viewer points at over plain HTTP — the account screen says which one is in use.
     *
     * Below API 23 there is no Keystore AES-GCM, so the key is stored in plaintext
     * there and the account card says so — the documented limitation, not a silent
     * one. A legacy plaintext value written before this release is returned once
     * and migrated in the background: the next read finds ciphertext.
     */
    val syncKey: Flow<String?> = dataStore.safeData().map { preferences ->
        val stored = preferences[SYNC_KEY_KEY]?.takeIf { it.isNotBlank() } ?: return@map null
        if (SyncKeyCrypto.isEncrypted(stored)) {
            val key = syncKeyKey ?: return@map null
            SyncKeyCrypto.decrypt(stored, key)
        } else {
            // Legacy plaintext from before this release: hand it back this
            // once, and encrypt it in the background so no plaintext key
            // remains in prefs after the first read.
            if (legacyMigrationStarted.compareAndSet(false, true)) {
                ioScope.launch { migrateLegacySyncKey(stored) }
            }
            // Do not hand plaintext back into the app: migration
            // re-emits ciphertext, until then signed-out.
            null
        }
    }

    suspend fun saveSyncKey(key: String?) {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() }
        // Never plaintext (minSdk 24 has Keystore AES-GCM): if
        // encryption is unavailable the key is not stored at all
        // and the install stays signed out, rather than leaking
        // the credential into prefs/backup.
        val encrypted = clean?.let { value ->
            syncKeyKey?.let {
                runCatching { SyncKeyCrypto.encrypt(value, it) }.getOrNull()
            }
        }
        if (clean != null && encrypted == null) {
            dataStore.edit { preferences -> preferences.remove(SYNC_KEY_KEY) }
            return
        }
        dataStore.edit { preferences ->
            if (clean == null) preferences.remove(SYNC_KEY_KEY)
            else encrypted?.let { preferences[SYNC_KEY_KEY] = it }
        }
        // Kids recovery follows the account: a sign-in or account switch
        // re-mints the salted-hash verifier from the new code (hash only,
        // the code is never stored for recovery). Signing out keeps the
        // verifier — the written-down code is still the parent's proof,
        // and Settings is PIN-locked in Kids Mode, so recovery must not
        // depend on being signed in.
        if (clean != null) refreshKidsRecoveryVerifier()
    }

    /**
     * Encrypt a legacy plaintext key in place. Only rewrites when the stored
     * value is still the one this read saw — a sign-out or re-sign-in in
     * between wins, and this migration never resurrects a key the viewer
     * already removed. No Keystore key (below API 23) means no migration:
     * the plaintext stays, and the account card documents it.
     */
    private suspend fun migrateLegacySyncKey(plaintext: String) {
        val key = syncKeyKey ?: return
        val encrypted = runCatching { SyncKeyCrypto.encrypt(plaintext, key) }
            .getOrNull() ?: return
        dataStore.edit { preferences ->
            if (preferences[SYNC_KEY_KEY] == plaintext) preferences[SYNC_KEY_KEY] = encrypted
        }
    }

    // ── The anonymous three-day trial ────────────────────────────────────────────
    //
    // Two numbers, not one: the seconds the SERVER said were left, and the instant this device
    // heard it. Keeping the pair is what lets the countdown survive a wrong wall clock — see
    // [com.raddstream.app.sync.DeviceTrial.secondsRemaining]. Storing `trial_expires_at` alone
    // would make a phone whose clock is a day fast lose a day nobody took from it.

    /** The trial's remaining seconds at the moment they were read; `0` means no trial recorded. */
    val trialSecondsRemaining: Flow<Double> = dataStore.safeData().map { preferences ->
        preferences[TRIAL_SECONDS_REMAINING_KEY] ?: 0.0
    }

    /** When this device read that answer, in epoch milliseconds. */
    val trialRecordedAtMs: Flow<Long> = dataStore.safeData().map { preferences ->
        preferences[TRIAL_RECORDED_AT_MS_KEY] ?: 0L
    }

    /**
     * Record one trial answer. Both values move together, always: a countdown stored without its
     * anchor would count down from whenever the anchor happened to be written.
     */
    suspend fun saveDeviceTrial(secondsRemaining: Double, recordedAtMs: Long) {
        dataStore.edit { preferences ->
            preferences[TRIAL_SECONDS_REMAINING_KEY] = secondsRemaining
            preferences[TRIAL_RECORDED_AT_MS_KEY] = recordedAtMs
        }
    }

    /**
     * True while a key this app minted silently has never been shown to the viewer.
     *
     * The anonymous route hands the plaintext exactly once, at the launch when nobody was looking
     * at a screen. Without this flag the app would have created an account whose only credential
     * can never be read again — and the Account card's existing sentence ("the full key was shown
     * once, when it was created") would be a lie about a key that was never shown at all. Cleared
     * when the viewer presses "Done showing this key".
     */
    val trialKeyUnseen: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[TRIAL_KEY_UNSEEN_KEY] ?: false
    }

    suspend fun saveTrialKeyUnseen(unseen: Boolean) {
        dataStore.edit { preferences ->
            if (unseen) preferences[TRIAL_KEY_UNSEEN_KEY] = true
            else preferences.remove(TRIAL_KEY_UNSEEN_KEY)
        }
    }

    /**
     * True once the viewer dismissed the Home trial note. Persisted, not session-only:
     * the note explains a one-time, three-day grant, and a viewer who dismissed it has
     * already read it — showing it again on every launch would nag about a trial that
     * is already understood. Written when the note is dismissed; the trial itself is
     * unaffected (the grant still counts down in the ledger).
     */
    val trialNoteDismissed: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[TRIAL_NOTE_DISMISSED_KEY] ?: false
    }

    /** Soft-update version the viewer dismissed; a newer latest
     *  prompts again, the same version never nags. Forced updates
     *  ignore this. */
    val dismissedUpdateVersion: Flow<Int> =
        dataStore.safeData().map { preferences ->
            preferences[DISMISSED_UPDATE_VERSION_KEY] ?: 0
        }

    suspend fun setDismissedUpdateVersion(versionCode: Int) {
        if (versionCode <= 0) return
        dataStore.edit { preferences ->
            val old = preferences[DISMISSED_UPDATE_VERSION_KEY] ?: 0
            if (versionCode > old) {
                preferences[DISMISSED_UPDATE_VERSION_KEY] = versionCode
            }
        }
    }

    suspend fun setTrialNoteDismissed(dismissed: Boolean) {
        dataStore.edit { preferences ->
            if (dismissed) preferences[TRIAL_NOTE_DISMISSED_KEY] = true
            else preferences.remove(TRIAL_NOTE_DISMISSED_KEY)
        }
    }

    /**
     * Gap A5: the last good Home as one JSON string (see
     * [com.raddstream.app.viewmodel.encodeHomeCache]). Written only after a
     * network load actually returned rows; a missing or corrupt value is
     * simply "no cache", never an error.
     */
    val homeCacheJson: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[HOME_CACHE_JSON_KEY]
    }

    suspend fun saveHomeCacheJson(json: String) {
        dataStore.edit { preferences -> preferences[HOME_CACHE_JSON_KEY] = json }
    }

    suspend fun clearHomeCacheJson() {
        dataStore.edit { preferences -> preferences.remove(HOME_CACHE_JSON_KEY) }
    }

    /**
     * Host-isolation generation two-phase state (27 Dec 2026):
     * (applied, pending) durable stamps "<server>\n<generation>".
     * Pending is written before the physical cache purge and
     * applied (removing pending, one edit) only after it, so a
     * kill mid-purge re-runs the purge on cold start instead of
     * serving stale copies behind a 304 forever.
     */
    suspend fun hostIsolationGenerationState(): Pair<String?, String?> {
        val preferences = dataStore.safeData().first()
        return preferences[HOST_ISOLATION_GENERATION_APPLIED_KEY] to
            preferences[HOST_ISOLATION_PURGE_PENDING_KEY]
    }

    suspend fun setHostIsolationPurgePending(stamp: String?) {
        dataStore.edit { preferences ->
            if (stamp == null) {
                preferences.remove(HOST_ISOLATION_PURGE_PENDING_KEY)
            } else {
                preferences[HOST_ISOLATION_PURGE_PENDING_KEY] = stamp
            }
        }
    }

    /** Commit: applied written and pending removed in ONE edit. */
    suspend fun setHostIsolationGenerationApplied(stamp: String) {
        dataStore.edit { preferences ->
            preferences[HOST_ISOLATION_GENERATION_APPLIED_KEY] = stamp
            preferences.remove(HOST_ISOLATION_PURGE_PENDING_KEY)
        }
    }

    /** Server switch: new server = first sight on its next config. */
    suspend fun clearHostIsolationGenerationState() {
        dataStore.edit { preferences ->
            preferences.remove(HOST_ISOLATION_GENERATION_APPLIED_KEY)
            preferences.remove(HOST_ISOLATION_PURGE_PENDING_KEY)
        }
    }

    /**
     * B5: true once this viewer has opened a title detail or started a
     * playback — the first browse or play. Kept as the first-browse
     * signal itself, written from the detail and player
     * choke points. Persisted, so one browse records it for good.
     */
    val firstBrowseDone: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FIRST_BROWSE_DONE_KEY] ?: false
    }

    suspend fun setFirstBrowseDone(done: Boolean) {
        dataStore.edit { preferences ->
            if (done) preferences[FIRST_BROWSE_DONE_KEY] = true
            else preferences.remove(FIRST_BROWSE_DONE_KEY)
        }
    }

    /**
     * One-time purge v2 of resume clocks banked up to Build 4994
     * (27 Dec 2026): shared clocks still painted on 4994, so rows
     * banked between the v1 purge and the drift-accept hardening
     * may belong to another title. True once v2 has run.
     */
    val resumeIdentityPurgeDone: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[RESUME_IDENTITY_PURGE_DONE_KEY] ?: false
    }

    suspend fun setResumeIdentityPurgeDone() {
        dataStore.edit { preferences ->
            preferences[RESUME_IDENTITY_PURGE_DONE_KEY] = true
        }
    }

    /**
     * Player defaults (plan §5 step 10, P36): the viewer's own switches, not the
     * operator's. Autoplay-next defaults ON (plan D4, Netflix's default) — the switch
     * in Settings is the promise, and the player reads this flow before advancing.
     * Autoplay-previews defaults ON, matching the hero carousel's own default; it gates
     * the Home hero, never a video. Default quality defaults to "auto" — the same word
     * the ladder uses ([com.raddstream.app.player.LadderForScope.AUTO]) — and a fixed
     * band only applies when the viewer picked a rung themselves, never by guessing.
     */
    val autoplayNext: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[AUTOPLAY_NEXT_KEY] ?: true
    }

    suspend fun saveAutoplayNext(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[AUTOPLAY_NEXT_KEY] = enabled
        }
    }

    // Hero migration (1 Jan 2027): old builds persisted the old
    // default false, freezing the hero forever even with panel
    // hero_autoplay=true. v2 key ignores that stored false; a
    // viewer who turns it off now writes v2 and is honoured.
    val autoplayPreviews: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[AUTOPLAY_PREVIEWS_V2_KEY] ?: true
    }

    suspend fun saveAutoplayPreviews(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[AUTOPLAY_PREVIEWS_KEY] = enabled
            preferences[AUTOPLAY_PREVIEWS_V2_KEY] = enabled
        }
    }

    val defaultQuality: Flow<String> = dataStore.safeData().map { preferences ->
        // Only the rungs Settings offers; anything else stored (an older
        // build, a hand-edited store) reads as Auto, never as a band the
        // player cannot honour.
        preferences[DEFAULT_QUALITY_KEY]?.takeIf { it in DEFAULT_QUALITY_BANDS } ?: "auto"
    }.distinctUntilChanged()

    /**
     * True once the viewer has picked a default quality in Settings — any rung,
     * "Auto" included. The player needs this apart from [defaultQuality]: "auto"
     * means both "never picked" and "picked Auto", and only the first starts
     * playback at 480p.
     */
    val defaultQualitySet: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences.contains(DEFAULT_QUALITY_KEY)
    }.distinctUntilChanged()

    suspend fun saveDefaultQuality(band: String) {
        // 3892: category label only (540->480 etc), Auto explicit.
        val safe = when {
            band.equals("auto", true) -> "auto"
            else -> QualityCategory.labelOf(band)?.takeIf { it in DEFAULT_QUALITY_BANDS } ?: "auto"
        }
        dataStore.edit { preferences ->
            preferences[DEFAULT_QUALITY_KEY] = safe
        }
    }

    /**
     * Exact/Smooth quality mode (2 Jan 2027): remembered across
     * restart/titles, Smooth default. Stored as its own word so
     * an older build's store simply has no value yet.
     */
    val qualityMode: Flow<String> = dataStore.safeData().map { preferences ->
        preferences[QUALITY_MODE_KEY]?.takeIf { it == "exact" || it == "smooth" }
            ?: "smooth"
    }.distinctUntilChanged()

    suspend fun saveQualityMode(mode: String) {
        val safe = if (mode.equals("exact", ignoreCase = true)) "exact" else "smooth"
        dataStore.edit { preferences -> preferences[QUALITY_MODE_KEY] = safe }
    }

    /** 3892 remembered choices: speed + aspect persist restart. */
    val playbackSpeed: Flow<Float> = dataStore.safeData().map { preferences ->
        (preferences[PLAYBACK_SPEED_KEY] ?: 1f).takeIf { it.isFinite() }?.coerceIn(0.25f, 4f) ?: 1f
    }

    suspend fun savePlaybackSpeed(speed: Float) {
        val safe = if (speed.isFinite()) speed.coerceIn(0.25f, 4f) else 1f
        dataStore.edit { it[PLAYBACK_SPEED_KEY] = safe }
    }

    val aspectMode: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[ASPECT_MODE_KEY]?.takeIf { it in ASPECT_MODES }
    }.distinctUntilChanged()

    suspend fun saveAspectMode(mode: String) {
        if (mode !in ASPECT_MODES) return
        dataStore.edit { it[ASPECT_MODE_KEY] = mode }
    }

    /** 3892 remembered external subtitle (title|uri|label). */
    val externalSubtitle: Flow<String?> = dataStore.safeData().map { it[EXTERNAL_SUBTITLE_KEY] }

    suspend fun saveExternalSubtitle(value: String?) {
        dataStore.edit {
            if (value.isNullOrBlank()) it.remove(EXTERNAL_SUBTITLE_KEY)
            else it[EXTERNAL_SUBTITLE_KEY] = value
        }
    }

    /** Drop the trial state with the credential: a signed-out device has no clock to show. */
    suspend fun clearDeviceTrial() {
        dataStore.edit { preferences ->
            preferences.remove(TRIAL_SECONDS_REMAINING_KEY)
            preferences.remove(TRIAL_RECORDED_AT_MS_KEY)
            preferences.remove(TRIAL_KEY_UNSEEN_KEY)
        }
    }

    /**
     * What the viewer typed about themselves, shown on the account card and nowhere else.
     *
     * This is display data, deliberately kept beside the key it describes and kept separate from
     * it: it is never hashed, never sent, and read by nothing that decides whether a request is
     * allowed. A mobile number identifies a person to their friends; it authenticates nobody, and
     * an earlier build of this app treated it as if it did. See
     * [com.raddstream.app.sync.SyncContract.accountLabel] for the rule that turns typed text into
     * this value, and [com.raddstream.app.sync.SyncContract.quickLoginKey] for the fact that it is
     * not an input to it.
     */
    val accountLabel: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[ACCOUNT_LABEL_KEY]?.takeIf { it.isNotBlank() }
    }

    suspend fun saveAccountLabel(label: String?) {
        val clean = label?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { preferences ->
            if (clean == null) preferences.remove(ACCOUNT_LABEL_KEY)
            else preferences[ACCOUNT_LABEL_KEY] = clean
        }
    }

    // ── The operator's remote switches ──────────────────────────────────────────
    //
    // Mirrored into DataStore rather than sampled from the network in every screen: the last
    // body we actually received is what the app obeys, so a dead server on launch leaves the
    // previous answer in force instead of silently reopening a catalog under maintenance.
    // Every one defaults to the app's historical behaviour (no maintenance, feature on).

    /** True while the operator has put the whole catalog behind a maintenance notice. */
    val maintenanceMode: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[MAINTENANCE_MODE_KEY] ?: false
    }

    /** Operator switch for background downloads; on unless the server says otherwise. */
    val downloadsFeatureEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FEATURE_DOWNLOADS_KEY] ?: true
    }.distinctUntilChanged()

    /** Operator switch for LAN sharing; on unless the server says otherwise. */
    val sharingFeatureEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FEATURE_SHARING_KEY] ?: true
    }

    /** Operator switch for catalog search; on unless the server says otherwise. */
    val searchFeatureEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FEATURE_SEARCH_KEY] ?: true
    }

    /**
     * Operator switch for Ghost/cinema mode; on unless the server says otherwise. It is the
     * only one of these that hides chrome rather than a feature, and an operator who turns it
     * off is saying this build must always show its controls — so the player obeys it even for
     * a viewer whose own saved choice was cinema.
     */
    val pureCinemaFeatureEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FEATURE_PURE_CINEMA_KEY] ?: true
    }

    /**
     * The four feature switches as one snapshot, for anything that has to hide or allow several
     * entry points at once. See [RemoteFeatures] for why the board travels as one object.
     */
    val remoteFeatures: Flow<RemoteFeatures> = combine(
        downloadsFeatureEnabled,
        sharingFeatureEnabled,
        searchFeatureEnabled,
        pureCinemaFeatureEnabled,
    ) { downloads, sharing, search, pureCinema ->
        RemoteFeatures(
            downloads = downloads,
            sharing = sharing,
            search = search,
            pureCinema = pureCinema,
        )
    }

    /**
     * Whether the operator has chosen to charge VIP for 1080p/4K. OFF until the server
     * positively says on (owner decision: feature_quality_gate=0 OFF live; the wire DTO
     * `VipRemoteFlags.qualityGate` already defaults false for the same reason). A fresh
     * install that never fetched remote config must not hide 1080p/4K behind a gate the
     * operator never turned on. The watcher overwrites this on the first fetched body
     * either way, so a stored `true` means the server positively said on.
     */
    val qualityGateEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FEATURE_QUALITY_GATE_KEY] ?: true
    }.distinctUntilChanged()

    /**
     * Operator switch for the three capped ad surfaces. Off unless the server says on, for the
     * same reason [qualityGateEnabled] is: an ad is not a feature a viewer already had, so a
     * deployment that never published the key must keep showing them nothing rather than
     * discovering a surface this app only knows how to cap.
     *
     * [com.raddstream.app.player.AdCadenceGovernor] reads this on every ask, which is what makes
     * flipping it off take effect inside the current window instead of after it expires.
     */
    val adsEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[FEATURE_ADS_KEY] ?: false
    }

    /**
     * Record one received remote-config body. A single write keeps the switches from a
     * torn refresh; the caller ([com.raddstream.app.data.RemoteConfigWatcher]) writes only
     * after a successful, fully decoded response.
     */
    suspend fun saveRemoteFlags(
        maintenanceMode: Boolean,
        downloadsEnabled: Boolean,
        sharingEnabled: Boolean,
        searchEnabled: Boolean,
        pureCinemaEnabled: Boolean,
        qualityGateEnabled: Boolean,
        adsEnabled: Boolean,
    ) {
        dataStore.edit { preferences ->
            preferences[MAINTENANCE_MODE_KEY] = maintenanceMode
            preferences[FEATURE_DOWNLOADS_KEY] = downloadsEnabled
            preferences[FEATURE_SHARING_KEY] = sharingEnabled
            preferences[FEATURE_SEARCH_KEY] = searchEnabled
            preferences[FEATURE_PURE_CINEMA_KEY] = pureCinemaEnabled
            preferences[FEATURE_QUALITY_GATE_KEY] = qualityGateEnabled
            preferences[FEATURE_ADS_KEY] = adsEnabled
        }
    }

    /**
     * The operator's theme, mirrored the same way as the remote switches above:
     * the last body we actually received is what the app paints, so a dead
     * server on launch leaves the previous theme in force. Every field
     * defaults to the app this build has always shipped (dark, brand accent,
     * hero on, 6 slides).
     */
    val themeSettings: Flow<PanelTheme> = dataStore.safeData().map { preferences ->
        PanelTheme(
            mode = preferences[THEME_MODE_KEY] ?: "dark",
            accent = preferences[THEME_ACCENT_KEY] ?: "",
            dynamicColor = preferences[THEME_DYNAMIC_COLOR_KEY] ?: false,
            heroAutoplay = preferences[THEME_HERO_AUTOPLAY_KEY] ?: true,
            heroIntervalS = preferences[THEME_HERO_INTERVAL_S_KEY] ?: 5, // owner auto slider: 5s default
            heroMax = preferences[THEME_HERO_MAX_KEY] ?: 6,
        )
    }

    /**
     * Panel control plane (app_tuning + control), mirrored like the theme:
     * last received body wins, a dead server leaves the previous values.
     * Consumers treat these as defaults - a viewer's own stored choice
     * always beats the panel (see PanelControlPolicy).
     */
    val panelControl: Flow<PanelControlState> = dataStore.safeData().map { preferences ->
        PanelControlState(
            seekSeconds = preferences[PANEL_SEEK_SECONDS_KEY] ?: 10,
            subtitleSizeSp = preferences[PANEL_SUBTITLE_SP_KEY] ?: 16,
            railCards = preferences[PANEL_RAIL_CARDS_KEY] ?: 20,
            searchSuggestions = preferences[PANEL_SUGGEST_KEY] ?: 5,
            adultGate = preferences[PANEL_ADULT_GATE_KEY] ?: true,
            externalSubsEnabled = preferences[PANEL_EXT_SUBS_KEY] ?: true,
            downloadWifiOnlyDefault = preferences[PANEL_WIFI_DL_KEY] ?: false,
            defaultRegion = UserRegion.normalize(preferences[PANEL_DEFAULT_REGION_KEY]),
            defaultAudioLanguage = preferences[PANEL_DEFAULT_AUDIO_KEY]
                ?.takeIf { it.isNotBlank() } ?: "hi",
            defaultSubtitleLanguage = preferences[PANEL_DEFAULT_SUBTITLE_KEY]
                ?.takeIf { it.isNotBlank() } ?: "en",
            subtitleDefaultOn = preferences[PANEL_SUBTITLE_DEFAULT_ON_KEY] ?: true,
            autoplayNext = preferences[PANEL_AUTOPLAY_NEXT_KEY] ?: true,
            stallSwitchSeconds = preferences[PANEL_STALL_SWITCH_KEY] ?: 10,
            firstFrameTimeoutSeconds = preferences[PANEL_FIRST_FRAME_KEY] ?: 8,
            configPollSeconds = preferences[PANEL_POLL_S_KEY] ?: 300,
            regionOrder = preferences[PANEL_REGION_ORDER_KEY]
                ?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
            catalogPageSize = preferences[PANEL_CATALOG_PAGE_SIZE_KEY] ?: 20,
            raceHosts = preferences[PANEL_RACE_HOSTS_KEY] ?: 3,
            downloadPartsMax = preferences[PANEL_DOWNLOAD_PARTS_MAX_KEY] ?: 8,
            downloadChunkMb = preferences[PANEL_DOWNLOAD_CHUNK_MB_KEY] ?: 4,
            maxParallelDownloads = (preferences[PANEL_MAX_PARALLEL_DOWNLOADS_KEY] ?: 2).coerceIn(1, 4),
            searchMinChars = preferences[PANEL_SEARCH_MIN_CHARS_KEY] ?: 1,
            searchResultLimit = preferences[PANEL_SEARCH_RESULT_LIMIT_KEY] ?: 20,
            adPrerollGapMin = preferences[PANEL_AD_PREROLL_GAP_MIN_KEY] ?: 25,
            adNativeEveryPosters = preferences[PANEL_AD_NATIVE_EVERY_KEY] ?: 12,
            adDailyCap = preferences[PANEL_AD_DAILY_CAP_KEY] ?: 0,
            rewardedVipHours = preferences[PANEL_REWARDED_VIP_HOURS_KEY] ?: 4,
            speedMax = preferences[PANEL_SPEED_MAX_KEY] ?: 4f,
            downloadDefaultQuality = preferences[PANEL_DOWNLOAD_DEFAULT_QUALITY_KEY] ?: "480p",
            searchPersonsEnabled = preferences[PANEL_SEARCH_PERSONS_KEY] ?: true,
            playEnabled = preferences[PANEL_PLAY_ENABLED_KEY] ?: true,
            downloadsEnabled = preferences[PANEL_DOWNLOADS_ENABLED_KEY] ?: true,
            homeSectionOrder = preferences[PANEL_HOME_ORDER_KEY]
                ?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
            premiumAccessModes = preferences[PANEL_PREMIUM_MODES_KEY]
                ?.split(",")?.mapNotNull { part ->
                    val kv = part.split("=", limit = 2)
                    if (kv.size == 2) kv[0] to (kv[1].toIntOrNull()?.coerceIn(0, 3) ?: 0) else null
                }?.toMap() ?: emptyMap(),
            audioBoostMaxPct = (preferences[PANEL_AUDIO_BOOST_MAX_KEY] ?: 200).coerceIn(100, 200),
            videoEnhanceDefault = (preferences[PANEL_VIDEO_ENHANCE_KEY] ?: 0).coerceIn(0, 3),
            subtitleStyleDefault = (preferences[PANEL_SUBTITLE_STYLE_KEY] ?: 0).coerceIn(0, 9),
            prewarmNextEnabled = preferences[PANEL_PREWARM_NEXT_KEY] ?: true,
            frameFreezeDecoderFallbackEnabled =
                preferences[PANEL_FRAME_FREEZE_DECODER_KEY] ?: true,
            prewarmCount = (preferences[PANEL_PREWARM_COUNT_KEY] ?: 12).coerceIn(0, 20),
            downloadQualityCapFree = (preferences[PANEL_DL_CAP_FREE_KEY] ?: 1080).coerceIn(480, 2160),
            futureGates = preferences[PANEL_FUTURE_GATES_KEY]
                ?.split(",")?.filter { it.isNotBlank() }?.associateWith { true } ?: emptyMap(),
            design = AppDesignTokens.decode(preferences[PANEL_DESIGN_KEY]),
        )
    }.distinctUntilChanged()

    suspend fun savePanelControl(state: PanelControlState) {
        dataStore.edit { preferences ->
            preferences[PANEL_SEEK_SECONDS_KEY] = state.seekSeconds
            preferences[PANEL_SUBTITLE_SP_KEY] = state.subtitleSizeSp
            preferences[PANEL_RAIL_CARDS_KEY] = state.railCards
            preferences[PANEL_SUGGEST_KEY] = state.searchSuggestions
            preferences[PANEL_ADULT_GATE_KEY] = state.adultGate
            preferences[PANEL_EXT_SUBS_KEY] = state.externalSubsEnabled
            preferences[PANEL_WIFI_DL_KEY] = state.downloadWifiOnlyDefault
            preferences[PANEL_DEFAULT_REGION_KEY] = state.defaultRegion
            preferences[PANEL_DEFAULT_AUDIO_KEY] = state.defaultAudioLanguage
            preferences[PANEL_DEFAULT_SUBTITLE_KEY] = state.defaultSubtitleLanguage
            preferences[PANEL_SUBTITLE_DEFAULT_ON_KEY] = state.subtitleDefaultOn
            preferences[PANEL_AUTOPLAY_NEXT_KEY] = state.autoplayNext
            preferences[PANEL_STALL_SWITCH_KEY] = state.stallSwitchSeconds
            preferences[PANEL_FIRST_FRAME_KEY] = state.firstFrameTimeoutSeconds
            preferences[PANEL_POLL_S_KEY] = state.configPollSeconds
            preferences[PANEL_REGION_ORDER_KEY] = state.regionOrder.joinToString(",")
            preferences[PANEL_CATALOG_PAGE_SIZE_KEY] = state.catalogPageSize
            preferences[PANEL_RACE_HOSTS_KEY] = state.raceHosts
            preferences[PANEL_DOWNLOAD_PARTS_MAX_KEY] = state.downloadPartsMax
            preferences[PANEL_DOWNLOAD_CHUNK_MB_KEY] = state.downloadChunkMb
            preferences[PANEL_MAX_PARALLEL_DOWNLOADS_KEY] = state.maxParallelDownloads
            preferences[PANEL_SEARCH_MIN_CHARS_KEY] = state.searchMinChars
            preferences[PANEL_SEARCH_RESULT_LIMIT_KEY] = state.searchResultLimit
            preferences[PANEL_AD_PREROLL_GAP_MIN_KEY] = state.adPrerollGapMin
            preferences[PANEL_AD_NATIVE_EVERY_KEY] = state.adNativeEveryPosters
            preferences[PANEL_AD_DAILY_CAP_KEY] = state.adDailyCap
            preferences[PANEL_REWARDED_VIP_HOURS_KEY] = state.rewardedVipHours
            preferences[PANEL_SPEED_MAX_KEY] = state.speedMax
            preferences[PANEL_DOWNLOAD_DEFAULT_QUALITY_KEY] = state.downloadDefaultQuality
            preferences[PANEL_SEARCH_PERSONS_KEY] = state.searchPersonsEnabled
            preferences[PANEL_PLAY_ENABLED_KEY] = state.playEnabled
            preferences[PANEL_DOWNLOADS_ENABLED_KEY] = state.downloadsEnabled
            preferences[PANEL_HOME_ORDER_KEY] = state.homeSectionOrder.joinToString(",")
            preferences[PANEL_PREMIUM_MODES_KEY] =
                state.premiumAccessModes.entries.joinToString(",") { "${it.key}=${it.value.coerceIn(0, 3)}" }
            preferences[PANEL_AUDIO_BOOST_MAX_KEY] = state.audioBoostMaxPct
            preferences[PANEL_VIDEO_ENHANCE_KEY] = state.videoEnhanceDefault
            preferences[PANEL_SUBTITLE_STYLE_KEY] = state.subtitleStyleDefault
            preferences[PANEL_PREWARM_NEXT_KEY] = state.prewarmNextEnabled
            preferences[PANEL_FRAME_FREEZE_DECODER_KEY] =
                state.frameFreezeDecoderFallbackEnabled
            preferences[PANEL_PREWARM_COUNT_KEY] = state.prewarmCount.coerceIn(0, 20)
            preferences[PANEL_DL_CAP_FREE_KEY] = state.downloadQualityCapFree
            preferences[PANEL_FUTURE_GATES_KEY] =
                state.futureGates.filterValues { it }.keys.joinToString(",")
            // Config safety: design/branding/codec stage for next
            // cold start only -- never mid-session/play/download.
            // Kill switch reverts to last-good backup at once;
            // invalid/newer/rollout-out ignored, active stays.
            val decision = ConfigSafety.decide(
                state.design,
                installKey = preferences[INSTALL_KEY] ?: "",
                quarantinedFingerprint =
                    preferences[DESIGN_QUARANTINE_FP_KEY] ?: "",
            )
            when (decision) {
                ConfigSafety.Decision.KILL_SWITCH_REVERT -> {
                    preferences[PANEL_DESIGN_KEY] =
                        preferences[PANEL_DESIGN_BACKUP_KEY]
                            ?: AppDesignTokens().encode()
                    preferences.remove(PANEL_DESIGN_PENDING_KEY)
                    preferences.remove(DESIGN_BOOT_VER_KEY)
                    preferences.remove(DESIGN_BOOT_FP_KEY)
                    preferences.remove(DESIGN_BOOT_COUNT_KEY)
                    // Backup is the last-good truth again: mark it
                    // stable so its boots never count toward a
                    // rollback to itself.
                    preferences[DESIGN_STABLE_FP_KEY] =
                        ConfigSafety.designFingerprint(
                            AppDesignTokens.decode(
                                preferences[PANEL_DESIGN_KEY]))
                }
                else -> {
                    // Premium/security fields are not design: they
                    // apply NOW, never next cold start. Staging the
                    // master switch/locks/plan left the whole first
                    // session (and every session until restart after
                    // a panel change) on the old, possibly free,
                    // rules. First-ever config applies whole.
                    if (decision ==
                        ConfigSafety.Decision.APPLY_NEXT_COLD_START
                    ) {
                        val activeRaw = preferences[PANEL_DESIGN_KEY]
                        if (activeRaw.isNullOrBlank()) {
                            preferences[PANEL_DESIGN_KEY] =
                                state.design.encode()
                        } else {
                            val d = state.design
                            val merged = AppDesignTokens.decode(activeRaw)
                                .copy(
                                    premiumEnabled = d.premiumEnabled,
                                    premiumForAll = d.premiumForAll,
                                    premiumLockedTitles = d.premiumLockedTitles,
                                    premiumFreeTitles = d.premiumFreeTitles,
                                    premiumLockedSeasons = d.premiumLockedSeasons,
                                    premiumFreeSeasons = d.premiumFreeSeasons,
                                    premiumLockedEpisodes = d.premiumLockedEpisodes,
                                    premiumFreeEpisodes = d.premiumFreeEpisodes,
                                    premiumLockedQualities = d.premiumLockedQualities,
                                    premiumFreeQualities = d.premiumFreeQualities,
                                    configSignature = d.configSignature,
                                ).also {
                                    it.premiumTrialDays = d.premiumTrialDays
                                    it.premiumFreeEpisodeLimit =
                                        d.premiumFreeEpisodeLimit
                                    it.premiumFreeQualityCap =
                                        d.premiumFreeQualityCap
                                    it.premiumFreeDownloadLimit =
                                        d.premiumFreeDownloadLimit
                                    it.premiumFreeMyListLimit =
                                        d.premiumFreeMyListLimit
                                    it.premiumFreeLiveTvLimit =
                                        d.premiumFreeLiveTvLimit
                                    it.premiumPriceText = d.premiumPriceText
                                    it.premiumTrialEnabled =
                                        d.premiumTrialEnabled
                                }
                            preferences[PANEL_DESIGN_KEY] = merged.encode()
                        }
                    }
                    // Only a differing APPLY body stages. A reverted,
                    // invalid, newer-schema or rollout-out body
                    // clears any older staged design instead of
                    // letting it promote at next cold start.
                    if (ConfigSafety.keepPending(
                            decision,
                            // Fingerprint, not raw encode: map order
                            // or a version/rollout-only republish is
                            // the same design, not a new staging.
                            ConfigSafety.designFingerprint(state.design) ==
                                ConfigSafety.designFingerprint(
                                    AppDesignTokens.decode(
                                        preferences[PANEL_DESIGN_KEY])),
                        )
                    ) {
                        preferences[PANEL_DESIGN_PENDING_KEY] =
                            state.design.encode()
                    } else {
                        preferences.remove(PANEL_DESIGN_PENDING_KEY)
                    }
                }
            }
        }
    }

    /**
     * Cold-start promotion: pending design becomes active, previous
     * active becomes last-good backup. Called once at process start,
     * before screens compose; never mid-session/playback/download.
     */
    /** Stable non-personal install key for rollout/test-device. */
    suspend fun installKey(): String {
        val existing = dataStore.safeData().first()[INSTALL_KEY]
        if (!existing.isNullOrBlank()) return existing
        val fresh = java.util.UUID.randomUUID().toString()
        dataStore.edit { preferences ->
            if (preferences[INSTALL_KEY].isNullOrBlank()) {
                preferences[INSTALL_KEY] = fresh
            }
        }
        return dataStore.safeData().first()[INSTALL_KEY] ?: fresh
    }

    /**
     * Persisted operator test-device registration for THIS
     * install key, confirmed by the signed config safety hashes
     * on the last config poll (RemoteConfigWatcher). Default
     * false = real user: no X-Device-Id header is ever sent.
     * Removing the id from panel cfg_test_device_ids clears
     * this on the next poll.
     */
    suspend fun testDeviceRegistered(): Boolean =
        dataStore.safeData().first()[TEST_DEVICE_REGISTERED_KEY] ?: false

    suspend fun setTestDeviceRegistered(registered: Boolean) {
        dataStore.edit { preferences ->
            preferences[TEST_DEVICE_REGISTERED_KEY] = registered
        }
    }

    suspend fun promotePendingDesign() {
        dataStore.edit { preferences ->
            val pending = preferences[PANEL_DESIGN_PENDING_KEY]
            if (!pending.isNullOrBlank()) {
                val tokens = AppDesignTokens.decode(pending)
                // Re-decide at promotion, not validate-only: rollout
                // / test-device / schema truth may have moved since
                // staging, and a staged copy must not promote past
                // the decision that would be made today.
                if (ConfigSafety.decide(
                        tokens,
                        installKey = preferences[INSTALL_KEY] ?: "",
                        quarantinedFingerprint =
                            preferences[DESIGN_QUARANTINE_FP_KEY] ?: "",
                    ) == ConfigSafety.Decision.APPLY_NEXT_COLD_START
                ) {
                    // Backup = last GOOD, not merely last active:
                    // an active design that never reached the 30s
                    // stable mark must not evict the proven backup
                    // a crash rollback would restore.
                    val activeRaw = preferences[PANEL_DESIGN_KEY]
                    val activeFp = ConfigSafety.designFingerprint(
                        AppDesignTokens.decode(activeRaw))
                    if (!activeRaw.isNullOrBlank() &&
                        (preferences[PANEL_DESIGN_BACKUP_KEY]
                            .isNullOrBlank() ||
                            activeFp ==
                                preferences[DESIGN_STABLE_FP_KEY])
                    ) {
                        preferences[PANEL_DESIGN_BACKUP_KEY] = activeRaw
                    }
                    preferences[PANEL_DESIGN_KEY] = pending
                } // refused staged config: discarded, last-good stays
                preferences.remove(PANEL_DESIGN_PENDING_KEY)
            }
            // Crash-loop guard: count cold starts on a design
            // fingerprint that never reached the 30s stable mark.
            // 3 = rollback + quarantine. Fingerprint, not
            // configVersion: a same-version republish with a
            // changed design must not inherit the stable mark.
            val activeTokens = AppDesignTokens.decode(
                preferences[PANEL_DESIGN_KEY])
            val activeFp = ConfigSafety.designFingerprint(activeTokens)
            // Migration: installs that proved stability under the
            // old version key keep that proof for this fingerprint
            // instead of re-counting boots from zero.
            if (preferences[DESIGN_STABLE_FP_KEY] == null &&
                preferences[DESIGN_STABLE_VER_KEY] ==
                    activeTokens.configVersion
            ) {
                preferences[DESIGN_STABLE_FP_KEY] = activeFp
            }
            if (activeFp != preferences[DESIGN_STABLE_FP_KEY]) {
                val count = if (preferences[DESIGN_BOOT_FP_KEY] ==
                    activeFp
                ) {
                    (preferences[DESIGN_BOOT_COUNT_KEY] ?: 0) + 1
                } else 1
                if (count >= ConfigSafety.CRASH_LOOP_LIMIT) {
                    // Quarantine first: the next cold-start poll
                    // re-delivers this exact design in full, and
                    // decide() must refuse to re-stage it.
                    preferences[DESIGN_QUARANTINE_FP_KEY] = activeFp
                    preferences[PANEL_DESIGN_BACKUP_KEY]?.let {
                        preferences[PANEL_DESIGN_KEY] = it
                    }
                    preferences.remove(PANEL_DESIGN_PENDING_KEY)
                    preferences.remove(DESIGN_BOOT_VER_KEY)
                    preferences.remove(DESIGN_BOOT_FP_KEY)
                    preferences.remove(DESIGN_BOOT_COUNT_KEY)
                    // The rolled-back backup is the new stable truth:
                    // without this its own boots counted toward a
                    // second rollback to itself every 3 cold starts.
                    preferences[DESIGN_STABLE_FP_KEY] =
                        ConfigSafety.designFingerprint(
                            AppDesignTokens.decode(
                                preferences[PANEL_DESIGN_KEY]))
                } else {
                    preferences[DESIGN_BOOT_FP_KEY] = activeFp
                    preferences[DESIGN_BOOT_COUNT_KEY] = count
                }
            }
        }
    }

    /** Active config survived 30s: mark stable, clear boot counter. */
    suspend fun markDesignStable() {
        dataStore.edit { preferences ->
            val fp = ConfigSafety.designFingerprint(
                AppDesignTokens.decode(preferences[PANEL_DESIGN_KEY]))
            preferences[DESIGN_STABLE_FP_KEY] = fp
            preferences[DESIGN_STABLE_VER_KEY] = AppDesignTokens.decode(
                preferences[PANEL_DESIGN_KEY]).configVersion
            // Proved stable on this device: quarantine lifts.
            if (preferences[DESIGN_QUARANTINE_FP_KEY] == fp) {
                preferences.remove(DESIGN_QUARANTINE_FP_KEY)
            }
            preferences.remove(DESIGN_BOOT_VER_KEY)
            preferences.remove(DESIGN_BOOT_FP_KEY)
            preferences.remove(DESIGN_BOOT_COUNT_KEY)
        }
    }

    /** Crash-loop rollback: restore last-good backup design. */
    suspend fun rollbackDesignToBackup() {
        dataStore.edit { preferences ->
            val backup = preferences[PANEL_DESIGN_BACKUP_KEY]
            if (!backup.isNullOrBlank()) {
                // Quarantine the design being rolled back from,
                // or the next poll simply re-stages it.
                preferences[DESIGN_QUARANTINE_FP_KEY] =
                    ConfigSafety.designFingerprint(
                        AppDesignTokens.decode(
                            preferences[PANEL_DESIGN_KEY]))
                preferences[PANEL_DESIGN_KEY] = backup
                preferences[DESIGN_STABLE_FP_KEY] =
                    ConfigSafety.designFingerprint(
                        AppDesignTokens.decode(backup))
            }
            preferences.remove(PANEL_DESIGN_PENDING_KEY)
            preferences.remove(DESIGN_BOOT_FP_KEY)
            preferences.remove(DESIGN_BOOT_COUNT_KEY)
        }
    }

    /** Record one received theme block, from the same successful poll as [saveRemoteFlags]. */
    suspend fun saveTheme(theme: PanelTheme) {
        dataStore.edit { preferences ->
            preferences[THEME_MODE_KEY] = theme.mode
            preferences[THEME_ACCENT_KEY] = theme.accent
            preferences[THEME_DYNAMIC_COLOR_KEY] = theme.dynamicColor
            preferences[THEME_HERO_AUTOPLAY_KEY] = theme.heroAutoplay
            preferences[THEME_HERO_INTERVAL_S_KEY] = theme.heroIntervalS
            preferences[THEME_HERO_MAX_KEY] = theme.heroMax
        }
    }

    /**
     * The operator's disclaimer, mirrored the same way as the theme:
     * the last body actually received is what the app shows, so a dead
     * server on launch leaves the previous disclaimer in force. Empty text
     * means "nothing published" — the dialog never opens on an empty text,
     * and a retraction (the operator clearing the text) clears it here too.
     * The version is what the app compares against what it has already
     * shown; a negative version is a typo and reads as 0.
     */
    val disclaimer: Flow<PanelDisclaimer> = dataStore.safeData().map { preferences ->
        PanelDisclaimer(
            text = preferences[DISCLAIMER_TEXT_KEY] ?: "",
            version = (preferences[DISCLAIMER_VERSION_KEY] ?: 0).coerceAtLeast(0),
            email = preferences[DISCLAIMER_EMAIL_KEY] ?: "",
        )
    }

    /** Record one received disclaimer, from the same successful poll as [saveTheme]. */
    suspend fun saveDisclaimer(disclaimer: PanelDisclaimer) {
        dataStore.edit { preferences ->
            preferences[DISCLAIMER_TEXT_KEY] = disclaimer.text
            preferences[DISCLAIMER_VERSION_KEY] = disclaimer.version.coerceAtLeast(0)
            preferences[DISCLAIMER_EMAIL_KEY] = disclaimer.email
        }
    }

    /**
     * The disclaimer version this install has already accepted. -1 means
     * "never shown one": a published version 0 still has to be shown once,
     * because 0 is a real version the operator may have published, not the
     * absence of one.
     */
    val disclaimerSeenVersion: Flow<Int> = dataStore.safeData().map { preferences ->
        preferences[DISCLAIMER_SEEN_VERSION_KEY] ?: -1
    }

    /** Record that the viewer read (and accepted) this disclaimer version. */
    suspend fun acceptDisclaimer(version: Int) {
        dataStore.edit { preferences ->
            preferences[DISCLAIMER_SEEN_VERSION_KEY] = version.coerceAtLeast(0)
        }
    }

    /**
     * Whether this install shares anonymous usage totals with the operator:
     * null means "never asked" (the first-run dialog is still due), true is
     * "share totals", false is "no thanks". The choice gates everything
     * Tracking A sends — headers, the usage block, and the counters
     * themselves — and it is changeable in Settings at any time.
     */
    val analyticsConsent: Flow<Boolean?> = dataStore.safeData().map { preferences ->
        when (preferences[ANALYTICS_CONSENT_KEY]) {
            "accepted" -> true
            "declined" -> false
            else -> null
        }
    }

    /**
     * When the current "accepted" answer was given, epoch millis — null
     * when consent is declined or never answered. This is the crash
     * queue's eligibility boundary: a crash recorded before this moment
     * happened while the toggle showed OFF (default or declined), so a
     * later yes must never upload it (device proof 31 Dec 2026: fresh
     * install, crash while default-OFF, toggling ON uploaded it 27->28).
     */
    val analyticsConsentGrantedAt: Flow<Long?> = dataStore.safeData().map { preferences ->
        preferences[ANALYTICS_CONSENT_GRANTED_AT_KEY]?.takeIf { it > 0 }
    }

    /** Record the viewer's answer to the first-run totals dialog. */
    suspend fun saveAnalyticsConsent(
        accepted: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        dataStore.edit { preferences ->
            val wasAccepted =
                preferences[ANALYTICS_CONSENT_KEY] == "accepted"
            preferences[ANALYTICS_CONSENT_KEY] = if (accepted) "accepted" else "declined"
            if (accepted) {
                // Stamp only the transition into accepted (or a legacy
                // accepted answer with no stamp yet): re-saving ON must
                // not move the boundary forward and expire crashes that
                // were recorded under the existing yes.
                if (!wasAccepted ||
                    preferences[ANALYTICS_CONSENT_GRANTED_AT_KEY] == null
                ) {
                    preferences[ANALYTICS_CONSENT_GRANTED_AT_KEY] = nowMs
                }
            } else {
                preferences.remove(ANALYTICS_CONSENT_GRANTED_AT_KEY)
            }
        }
    }

    /**
     * The grant stamp for an accepted answer, minting it now when a
     * pre-stamp build left an accepted answer without one. Minting at
     * first refresh after upgrade is deliberate and fail-closed: the
     * true grant moment is unknown, so crashes queued before the
     * upgrade cannot be proven consented and expire instead of
     * uploading. Returns 0 when consent is not accepted.
     */
    suspend fun ensureAnalyticsConsentGrantedAt(
        nowMs: Long = System.currentTimeMillis(),
    ): Long {
        analyticsConsentGrantedAt.first()?.let { return it }
        var stamp = 0L
        dataStore.edit { preferences ->
            if (preferences[ANALYTICS_CONSENT_KEY] == "accepted") {
                if (preferences[ANALYTICS_CONSENT_GRANTED_AT_KEY] == null) {
                    preferences[ANALYTICS_CONSENT_GRANTED_AT_KEY] = nowMs
                }
                stamp = preferences[ANALYTICS_CONSENT_GRANTED_AT_KEY] ?: 0L
            }
        }
        return stamp
    }

    /**
     * Back to never-asked (no answer, no grant stamp). Internal seam:
     * tests need the fresh-install state the shared test store cannot
     * otherwise return to; no production caller resets an answer.
     */
    internal suspend fun clearAnalyticsConsent() {
        dataStore.edit { preferences ->
            preferences.remove(ANALYTICS_CONSENT_KEY)
            preferences.remove(ANALYTICS_CONSENT_GRANTED_AT_KEY)
        }
    }

    /**
     * Frame-audit O1 (29 Nov 2026): when the viewer tapped "Skip for
     * now" on the totals dialog, in epoch millis — null when never
     * skipped. A skip is an answer too: the dialog must not return on
     * the next launch (the old in-memory flag died with the process,
     * so a warm start re-asked). The dialog re-appears at most once
     * more, and only after [ANALYTICS_SKIP_REASK_DELAY_MS] have passed
     * — never on the next launch.
     */
    val analyticsConsentSkippedAt: Flow<Long?> = dataStore.safeData().map { preferences ->
        preferences[ANALYTICS_CONSENT_SKIPPED_AT_KEY]
    }

    /** Record a "Skip for now" on the totals dialog, with the time. */
    suspend fun saveAnalyticsConsentSkipped(nowMs: Long = System.currentTimeMillis()) {
        dataStore.edit { preferences ->
            preferences[ANALYTICS_CONSENT_SKIPPED_AT_KEY] = nowMs
        }
    }


    /**
     * The random id this install reports as `X-Install-Id`, or null when none
     * was minted yet. Minting happens only for a viewer who said yes (see
     * [ensureInstallUuid]): an id that exists before consent would be an
     * identifier stored for a viewer who never agreed to be counted.
     */
    suspend fun installUuid(): String? = dataStore.safeData().map { preferences ->
        preferences[INSTALL_UUID_KEY]?.takeIf { it.isNotBlank() }
    }.first()

    /** Mint the install id if there is none yet, and return it. */
    suspend fun ensureInstallUuid(): String {
        installUuid()?.let { return it }
        val minted = newInstallUuid()
        dataStore.edit { preferences ->
            preferences[INSTALL_UUID_KEY] = minted
        }
        return installUuid() ?: minted
    }

    /**
     * The best picture a free viewer may play, as the operator set it:
     * "480p" or "720p". Anything else the server sent — a typo, an older
     * deployment — reads as the shipped "480p", the standing launch
     * default: playback always starts at 480p unless the viewer set
     * their own default.
     */
    val freeQualityCap: Flow<String> = dataStore.safeData().map { preferences ->
        com.raddstream.app.network.PanelKnobs.normalizeFreeQualityCap(
            preferences[FREE_QUALITY_CAP_KEY])
    }.distinctUntilChanged()

    /** Record one received free quality cap, from the same successful poll as [saveTheme]. */
    suspend fun saveFreeQualityCap(cap: String) {
        dataStore.edit { preferences ->
            preferences[FREE_QUALITY_CAP_KEY] =
                com.raddstream.app.network.PanelKnobs
                    .normalizeFreeQualityCap(cap)
        }
    }

    // ── The device prober's remote config + the viewer's own switch ─────────
    //
    // Mirrored from the `probe` block of the same successful remote-config
    // body as the switches above: the last body actually received is what
    // the prober obeys, so a dead server on launch leaves the previous
    // config in force. Every field defaults to the shipped behaviour
    // (on, daily, 10 per batch, 100 per day). The watcher writes only
    // when the body actually carried a `probe` block — an older
    // deployment must never overwrite the operator's live values with
    // shipped defaults. The viewer's switch is separate and defaults ON:
    // turning it off stops assignments and reports, and changes nothing
    // else about the app.

    /** The operator's prober config, as last received (or the shipped defaults). */
    override val probeConfig: Flow<ProbeConfig> = dataStore.safeData().map { preferences ->
        ProbeConfig(
            enabled = preferences[PROBE_ENABLED_KEY] ?: true,
            frequency = ProbeFrequency.entries.firstOrNull {
                it.wire == preferences[PROBE_FREQUENCY_KEY]
            } ?: ProbeFrequency.DAILY,
            batchSize = preferences[PROBE_BATCH_SIZE_KEY] ?: ProbeConfig.DEFAULT_BATCH_SIZE,
            dailyCap = preferences[PROBE_DAILY_CAP_KEY] ?: ProbeConfig.DEFAULT_DAILY_CAP,
            assignPolicy = preferences[PROBE_ASSIGN_POLICY_KEY]
                ?: ProbeConfig.DEFAULT_ASSIGN_POLICY,
            assignTarget = preferences[PROBE_ASSIGN_TARGET_KEY] ?: "",
            minRecheckIntervalSeconds = preferences[PROBE_MIN_RECHECK_KEY]
                ?: ProbeConfig.DEFAULT_MIN_RECHECK_INTERVAL_S,
        )
    }

    /** Record one received prober block, from the same successful poll as [saveRemoteFlags]. */
    suspend fun saveProbeConfig(config: ProbeConfig) {
        dataStore.edit { preferences ->
            preferences[PROBE_ENABLED_KEY] = config.enabled
            preferences[PROBE_FREQUENCY_KEY] = config.frequency.wire
            preferences[PROBE_BATCH_SIZE_KEY] = config.batchSize
            preferences[PROBE_DAILY_CAP_KEY] = config.dailyCap
            preferences[PROBE_ASSIGN_POLICY_KEY] = config.assignPolicy
            preferences[PROBE_ASSIGN_TARGET_KEY] = config.assignTarget
            preferences[PROBE_MIN_RECHECK_KEY] = config.minRecheckIntervalSeconds
        }
    }

    /** The viewer's own helper consent switch; default OFF, off anytime. */
    override val probeUserEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[PROBE_USER_ENABLED_KEY] ?: false
    }

    /** Panel helper master/caps for the prober; default OFF. */
    override val designTokens: Flow<AppDesignTokens> = dataStore.safeData().map { preferences ->
        AppDesignTokens.decode(preferences[PANEL_DESIGN_KEY])
    }

    suspend fun saveProbeUserEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[PROBE_USER_ENABLED_KEY] = enabled }
    }

    /** Optional signed helper pack store (script text only). */
    fun helperPackStore(): HelperPackStore =
        HelperPackStore(java.io.File(context.filesDir, "helper-pack"))

    /**
     * The last entitlement the ledger confirmed, mirrored here so a restart does not have to
     * wait for a round trip before it knows what this account may play. It is a CACHE of the
     * server's answer, never a second authority: a signed-out device clears it, and every
     * successful `GET /api/v2/account/entitlement` overwrites it.
     */
    val storedEntitlement: Flow<AccountEntitlement?> = dataStore.safeData().map { preferences ->
        val vip = preferences[VIP_ACTIVE_KEY] ?: return@map null
        AccountEntitlement(
            vip = vip,
            vipUntil = preferences[VIP_UNTIL_KEY] ?: 0.0,
            pending = preferences[VIP_PENDING_CLAIM_KEY] ?: false,
            vipCancelledAt = preferences[VIP_CANCELLED_AT_KEY],
        )
    }

    suspend fun saveEntitlement(entitlement: AccountEntitlement) {
        dataStore.edit { preferences ->
            preferences[VIP_ACTIVE_KEY] = entitlement.vip
            preferences[VIP_UNTIL_KEY] = entitlement.vipUntil
            preferences[VIP_PENDING_CLAIM_KEY] = entitlement.pending
            val cancelledAt = entitlement.vipCancelledAt
            if (cancelledAt != null && cancelledAt > 0.0) {
                preferences[VIP_CANCELLED_AT_KEY] = cancelledAt
            } else {
                preferences.remove(VIP_CANCELLED_AT_KEY)
            }
        }
    }

    suspend fun clearStoredEntitlement() {
        dataStore.edit { preferences ->
            preferences.remove(VIP_ACTIVE_KEY)
            preferences.remove(VIP_UNTIL_KEY)
            preferences.remove(VIP_PENDING_CLAIM_KEY)
            preferences.remove(VIP_CANCELLED_AT_KEY)
        }
    }

    val vipPendingCancel: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[VIP_PENDING_CANCEL_KEY] ?: false
    }

    val vipPendingCancelReason: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[VIP_PENDING_CANCEL_REASON_KEY]
    }

    suspend fun setVipPendingCancel(pending: Boolean, reason: String? = null) {
        dataStore.edit { preferences ->
            if (pending) {
                preferences[VIP_PENDING_CANCEL_KEY] = true
                if (reason != null && reason.isNotBlank()) {
                    preferences[VIP_PENDING_CANCEL_REASON_KEY] = reason
                } else {
                    preferences.remove(VIP_PENDING_CANCEL_REASON_KEY)
                }
            } else {
                preferences.remove(VIP_PENDING_CANCEL_KEY)
                preferences.remove(VIP_PENDING_CANCEL_REASON_KEY)
            }
        }
    }

    // ── The playback & display preferences ──────────────────────────────────────
    //
    // All five are stored here rather than left in a ViewModel because a preference the
    // app forgets on process death is a control that lies: the chip row shows the tap for
    // the rest of the session and then silently reverts. Each default is the value the
    // consumer would have chosen anyway, so an install that never opens this screen
    // behaves exactly as it did before these keys existed.

    /** [com.raddstream.app.viewmodel.ImageQuality] enum name; `AUTO` unless told otherwise. */
    val imageQualityChoice: Flow<String> = dataStore.safeData().map { preferences ->
        preferences[IMAGE_QUALITY_KEY] ?: DEFAULT_IMAGE_QUALITY
    }

    suspend fun saveImageQualityChoice(name: String) {
        dataStore.edit { preferences -> preferences[IMAGE_QUALITY_KEY] = name }
    }

    /**
     * May posters be fetched while on metered mobile data? Default ON
     * (slow-SIM fix): default OFF meant a SIM-only viewer who never
     * opened Settings got no poster request at all, forever. An
     * explicit stored OFF still wins; only the never-touched default
     * changes. Metered widths are capped small in ImageSizingPolicy.
     */
    val mobileDataAllowed: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[MOBILE_DATA_KEY] ?: true
    }

    suspend fun saveMobileDataAllowed(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[MOBILE_DATA_KEY] = enabled }
    }

    /**
     * Data Saver: on mobile data, titles start at 480p and the server is
     * asked for its data-saving copy. Off by default (26 Dec owner:
     * Pakistan Wi-Fi is slow, mobile is fast with big packages — data
     * saver only when the user turns it on in Settings).
     */
    val dataSaver: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[DATA_SAVER_KEY] ?: false
    }.distinctUntilChanged()

    suspend fun saveDataSaver(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[DATA_SAVER_KEY] = enabled }
    }

    /**
     * Downloads only on Wi-Fi. On by default — a kept title is hundreds of
     * megabytes, and starting one on mobile data by accident is the expensive
     * mistake this exists to prevent. The viewer can switch it off in
     * Settings; the download then starts on whatever network is up.
     */
    val wifiOnlyDownloads: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[WIFI_ONLY_DOWNLOADS_KEY] ?: true
    }.distinctUntilChanged()

    suspend fun saveWifiOnlyDownloads(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[WIFI_ONLY_DOWNLOADS_KEY] = enabled }
    }

    /**
     * Data Saver mode — the all-time data totals (Dec 2026). The session
     * counters live in [DataUsageTracker]; these are the persisted totals
     * the Settings "Data used" row reads. Flushed in 1 MB steps by the
     * tracker, so a hot path never writes per segment.
     */
    val dataUsageStreamedBytes: Flow<Long> = dataStore.safeData().map { preferences ->
        preferences[DATA_USAGE_STREAMED_BYTES_KEY] ?: 0L
    }

    val dataUsageDownloadedBytes: Flow<Long> = dataStore.safeData().map { preferences ->
        preferences[DATA_USAGE_DOWNLOADED_BYTES_KEY] ?: 0L
    }

    /** Add freshly counted bytes to the all-time totals, in one edit. */
    suspend fun addDataUsage(streamedBytes: Long, downloadedBytes: Long) {
        if (streamedBytes <= 0L && downloadedBytes <= 0L) return
        dataStore.edit { preferences ->
            if (streamedBytes > 0L) {
                preferences[DATA_USAGE_STREAMED_BYTES_KEY] =
                    (preferences[DATA_USAGE_STREAMED_BYTES_KEY] ?: 0L) + streamedBytes
            }
            if (downloadedBytes > 0L) {
                preferences[DATA_USAGE_DOWNLOADED_BYTES_KEY] =
                    (preferences[DATA_USAGE_DOWNLOADED_BYTES_KEY] ?: 0L) + downloadedBytes
            }
        }
    }

    /**
     * Data Saver mode — downloads deferred to Wi-Fi (Dec 2026). A download
     * the viewer asked for on mobile data while Wi-Fi-only is on is not
     * refused; it waits here until Wi-Fi arrives (or the viewer taps
     * "Download now"). The ids are the download rows' ids.
     */
    val deferredDownloads: Flow<Set<String>> = dataStore.safeData().map { preferences ->
        preferences[DEFERRED_DOWNLOADS_KEY] ?: emptySet()
    }.distinctUntilChanged()

    suspend fun deferDownload(id: String) {
        dataStore.edit { preferences ->
            val current = preferences[DEFERRED_DOWNLOADS_KEY] ?: emptySet()
            preferences[DEFERRED_DOWNLOADS_KEY] = current + id
        }
    }

    suspend fun clearDownloadDeferral(id: String) {
        dataStore.edit { preferences ->
            val current = preferences[DEFERRED_DOWNLOADS_KEY] ?: emptySet()
            preferences[DEFERRED_DOWNLOADS_KEY] = current - id
        }
    }

    /**
     * Delete a finished movie's download on its own, to free the space. Off
     * by default (user decision 04:42 PKT 20 Nov — auto-deleting files a
     * viewer downloaded is the kind of surprise that loses trust); the
     * viewer can switch it on in Settings, and a series keep is never
     * touched — one watched episode does not mean the season file is done.
     * The notice names what was deleted.
     */
    val autoDeleteWatched: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[AUTO_DELETE_WATCHED_KEY] ?: false
    }

    suspend fun saveAutoDeleteWatched(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[AUTO_DELETE_WATCHED_KEY] = enabled }
    }

    /**
     * Smart Downloads (plan E2): when ON, the next unwatched episode of
     * each series the viewer follows downloads itself on Wi-Fi, so it is
     * ready offline. OFF by default — an automatic download is a choice
     * the viewer has to make, not one the app makes for them. The pass
     * is always Wi-Fi-only and stops below the 500 MB free-space floor,
     * independent of [wifiOnlyDownloads].
     */
    val smartDownloadsEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[SMART_DOWNLOADS_KEY] ?: false
    }

    suspend fun saveSmartDownloadsEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[SMART_DOWNLOADS_KEY] = enabled }
    }

    /**
     * Lane C: the Smart Downloads schedule — automatic episodes only
     * start inside a daily window (night 23:00-07:00 by default).
     * OFF by default: any hour, exactly as before. Free for everyone;
     * no panel or premium gate reads this.
     */
    val smartDownloadSchedule:
        Flow<com.raddstream.app.data.downloads.DownloadSchedule> =
        dataStore.safeData().map { preferences ->
            com.raddstream.app.data.downloads.DownloadSchedule(
                enabled = preferences[SMART_DOWNLOAD_SCHEDULE_KEY] ?: false,
                startHour = preferences[SMART_DOWNLOAD_SCHEDULE_START_KEY]
                    ?: com.raddstream.app.data.downloads.DownloadSchedule.DEFAULT_START_HOUR,
                endHour = preferences[SMART_DOWNLOAD_SCHEDULE_END_KEY]
                    ?: com.raddstream.app.data.downloads.DownloadSchedule.DEFAULT_END_HOUR,
            )
        }

    suspend fun saveSmartDownloadScheduleEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[SMART_DOWNLOAD_SCHEDULE_KEY] = enabled
        }
    }

    /**
     * REA #5 (Netflix, Nov 2026): how much space Downloads For You may
     * use, in whole gigabytes — the user-chosen budget ("Choose how many
     * GB of movies and shows you want downloaded for you"). 2 GB by
     * default: enough for a few episodes, small enough that an automatic
     * download never eats the phone. The runner counts only episodes
     * still on the device, and an episode whose size the server never
     * stated counts as zero — never as a guess.
     */
    val downloadsForYouCapGb: Flow<Int> = dataStore.safeData().map { preferences ->
        preferences[DOWNLOADS_FOR_YOU_CAP_GB_KEY]
            ?.takeIf { it in DOWNLOADS_FOR_YOU_CAP_OPTIONS }
            ?: DOWNLOADS_FOR_YOU_CAP_DEFAULT_GB
    }

    suspend fun saveDownloadsForYouCapGb(gb: Int) {
        val safe = if (gb in DOWNLOADS_FOR_YOU_CAP_OPTIONS) gb else DOWNLOADS_FOR_YOU_CAP_DEFAULT_GB
        dataStore.edit { preferences -> preferences[DOWNLOADS_FOR_YOU_CAP_GB_KEY] = safe }
    }

    /**
     * P2-5 (B-23): enter picture-in-picture automatically when the viewer
     * leaves the player while a VOD title is playing. ON by default — the
     * 2027 default for a video app — and the viewer can turn it off in
     * Settings → Player. The system setting still wins at entry time (see
     * isPipAllowedBySystem): if PiP is off for this app in the system
     * settings, the auto-enter silently skips. Live never auto-enters.
     */
    val autoPip: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[AUTO_PIP_KEY] ?: true
    }

    suspend fun saveAutoPip(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[AUTO_PIP_KEY] = enabled }
    }

    /** How long an offline keep survives before the sweeper deletes it: 3 or 6 hours. */
    val keepTtlHours: Flow<Int> = dataStore.safeData().map { preferences ->
        preferences[KEEP_TTL_KEY]?.takeIf { it == KEEP_TTL_HOURS_3 || it == KEEP_TTL_HOURS_6 }
            ?: DEFAULT_KEEP_TTL_HOURS
    }

    suspend fun saveKeepTtlHours(hours: Int) {
        val safe = if (hours == KEEP_TTL_HOURS_6) KEEP_TTL_HOURS_6 else KEEP_TTL_HOURS_3
        dataStore.edit { preferences -> preferences[KEEP_TTL_KEY] = safe }
    }

    /**
     * Preferred subtitle language as the user named it; null means "never set" (the region's
     * default applies — see [com.raddstream.app.player.LanguageDefaults]), and the literal
     * [SUBTITLE_OFF] means off. Off used to be stored as a removal, which made it
     * indistinguishable from never-set; an explicit Off stored as nothing would come back as
     * the region's English on the next playback.
     */
    val preferredSubtitleLanguage: Flow<String?> = dataStore.safeData().map { preferences ->
        // 3960 panel consumption: user pick wins; otherwise panel
        // subtitle_default_on / default_subtitle_language decide.
        preferences[PREFERRED_SUBTITLE_LANGUAGE_KEY] ?: when {
            preferences[PANEL_SUBTITLE_DEFAULT_ON_KEY] == false -> SUBTITLE_OFF
            else -> preferences[PANEL_DEFAULT_SUBTITLE_KEY]?.takeIf { it.isNotBlank() }
        }
    }.distinctUntilChanged()

    suspend fun savePreferredSubtitleLanguage(language: String?) {
        val clean = language?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { preferences ->
            if (clean == null) preferences.remove(PREFERRED_SUBTITLE_LANGUAGE_KEY)
            else preferences[PREFERRED_SUBTITLE_LANGUAGE_KEY] = clean
        }
    }

    /**
     * How subtitles look: size, vertical seat, weight, plate, colour, font, edge, and whether
     * an embedded track keeps its own styles — one snapshot of eight keys. Read as one value
     * so a style cannot land on the player half-applied, and so the sheet's controls and the
     * two render paths always agree on what the viewer asked for.
     *
     * [com.raddstream.app.player.SubtitleUiSettings.delayMs] is deliberately NOT stored HERE.
     * The sync sheet promises to hold the offset per title, and a delay is a correction to
     * one file's muxing, not a taste: carrying yesterday's +4.2s onto the next title would
     * make subtitles wrong on a file that never needed it — so it lives per work in
     * [com.raddstream.app.data.local.TitleSyncPrefs] instead, keyed by workRef, and the
     * player re-applies its live offset through `withDelay` whenever this flow answers.
     */
    val subtitleStyle: Flow<SubtitleUiSettings> = dataStore.safeData().map { preferences ->
        subtitleStyleOf(
            // Viewer never set a size: panel subtitle_size_sp is the default.
            sizePercent = preferences[SUBTITLE_SIZE_KEY]
                ?: PanelControlState(subtitleSizeSp = preferences[PANEL_SUBTITLE_SP_KEY] ?: 16)
                    .subtitleSizePercentDefault,
            bottomFraction = preferences[SUBTITLE_BOTTOM_FRACTION_KEY],
            bold = preferences[SUBTITLE_BOLD_KEY],
            textBackground = preferences[SUBTITLE_BACKGROUND_KEY],
            colour = preferences[SUBTITLE_COLOUR_KEY],
            font = preferences[SUBTITLE_FONT_KEY],
            edge = preferences[SUBTITLE_EDGE_KEY],
            useEmbeddedStyles = preferences[SUBTITLE_EMBEDDED_STYLES_KEY],
        )
    }

    /** Remember the look. Clamped on the way in, so the store never holds an unusable style. */
    suspend fun saveSubtitleStyle(style: SubtitleUiSettings) {
        val safe = style.clamped()
        dataStore.edit { preferences ->
            preferences[SUBTITLE_SIZE_KEY] = safe.sizePercent
            preferences[SUBTITLE_BOTTOM_FRACTION_KEY] = safe.bottomFraction
            preferences[SUBTITLE_BOLD_KEY] = safe.bold
            preferences[SUBTITLE_BACKGROUND_KEY] = safe.textBackground
            preferences[SUBTITLE_COLOUR_KEY] = safe.colour.wireName
            preferences[SUBTITLE_FONT_KEY] = safe.font.wireName
            preferences[SUBTITLE_EDGE_KEY] = safe.edge.wireName
            preferences[SUBTITLE_EMBEDDED_STYLES_KEY] = safe.useEmbeddedStyles
        }
    }

    /**
     * Change only the subtitle size, atomically: the current style is read
     * inside the same store edit that writes it, so a style change made
     * elsewhere (the player sheet) between a separate read and write can
     * never be clobbered back.
     */
    suspend fun saveSubtitleSizePercent(percent: Int) {
        val safe = percent.coerceIn(50, 200)
        dataStore.edit { preferences ->
            val current = subtitleStyleOf(
                sizePercent = preferences[SUBTITLE_SIZE_KEY],
                bottomFraction = preferences[SUBTITLE_BOTTOM_FRACTION_KEY],
                bold = preferences[SUBTITLE_BOLD_KEY],
                textBackground = preferences[SUBTITLE_BACKGROUND_KEY],
                colour = preferences[SUBTITLE_COLOUR_KEY],
                font = preferences[SUBTITLE_FONT_KEY],
                edge = preferences[SUBTITLE_EDGE_KEY],
                useEmbeddedStyles = preferences[SUBTITLE_EMBEDDED_STYLES_KEY],
            )
            preferences[SUBTITLE_SIZE_KEY] = current.copy(sizePercent = safe).clamped().sizePercent
        }
    }

    /**
     * APK4634: change only the subtitle black plate, atomically —
     * Languages/Settings now offer it beside size (the player sheet
     * always did), and a read-then-write could clobber size/colour.
     */
    suspend fun saveSubtitleBackground(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[SUBTITLE_BACKGROUND_KEY] = enabled
        }
    }

    /** Dynamic colour from the wallpaper: OFF, because the brand scheme is the design. */
    val dynamicColorEnabled: Flow<Boolean> = dataStore.safeData().map { preferences ->
        preferences[DYNAMIC_COLOR_KEY] ?: false
    }

    suspend fun saveDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[DYNAMIC_COLOR_KEY] = enabled }
    }

    /**
     * The player's chrome mode: [com.raddstream.app.player.ViewMode] enum name, `STANDARD`
     * unless the viewer opted into Ghost. Persisted for the same reason as the other rows
     * above — a viewer who watches in a chrome-less frame every night should not have to
     * re-enter it for every episode, and a player that forgets it is a control that lies.
     * An unreadable stored name is [DEFAULT_VIEW_MODE], never a guess.
     */
    val viewModeChoice: Flow<String> = dataStore.safeData().map { preferences ->
        preferences[VIEW_MODE_KEY]?.takeIf { it == VIEW_MODE_STANDARD || it == VIEW_MODE_PURE_CINEMA }
            ?: DEFAULT_VIEW_MODE
    }

    suspend fun saveViewModeChoice(name: String) {
        val safe = if (name == VIEW_MODE_PURE_CINEMA) VIEW_MODE_PURE_CINEMA else VIEW_MODE_STANDARD
        dataStore.edit { preferences -> preferences[VIEW_MODE_KEY] = safe }
    }

    /**
     * MX idea #3 decoder mode, with the 30 Dec 2026 correction:
     * SOFTWARE is a per-title rescue and is NEVER persisted — a
     * stored SW taxed every later title's CPU until the viewer
     * found the chip again. Only HW/HW+ persist; a legacy stored
     * SOFTWARE reads back as HARDWARE (see
     * [com.raddstream.app.player.DecoderMode.fromPersistedName]),
     * and saving SOFTWARE stores HARDWARE so the DataStore echo
     * can never resurrect it. An unreadable stored name is
     * [DEFAULT_DECODER_MODE], never a guess.
     */
    val decoderMode: Flow<String> = dataStore.safeData().map { preferences ->
        com.raddstream.app.player.DecoderMode
            .fromPersistedName(preferences[DECODER_MODE_KEY]).name
    }

    suspend fun saveDecoderMode(name: String) {
        val safe = com.raddstream.app.player.DecoderMode
            .persistedName(com.raddstream.app.player.DecoderMode.fromName(name))
        dataStore.edit { preferences -> preferences[DECODER_MODE_KEY] = safe }
    }

    // ── MX idea #7: Kids Lock ─────────────────────────────────────────────
    //
    // The parent's 4-digit PIN, stored only as a salted SHA-256 hash —
    // never plaintext, never in a log. The salt is a random UUID minted
    // at setup and stored beside the hash, so two installs with the same
    // PIN store different hashes. Forgot-PIN recovery proves ownership
    // with the account code: only a separate salted, domain-separated
    // hash of that code is kept here as the verifier — the code itself
    // is never stored for recovery, displayed, or logged, and a verified
    // code only authorizes setting a new PIN twice (it never unlocks or
    // exits Kids Mode). No clear-data reset, no answerable question.
    // See [com.raddstream.app.viewmodel.KidsLock].

    /** The salted hash of the parent PIN, or null when no PIN is set. */
    val kidsLockPinHash: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[KIDS_LOCK_PIN_HASH_KEY]?.takeIf { it.isNotBlank() }
    }

    /** The salt the hash above was minted with, or null when no PIN is set. */
    val kidsLockSalt: Flow<String?> = dataStore.safeData().map { preferences ->
        preferences[KIDS_LOCK_SALT_KEY]?.takeIf { it.isNotBlank() }
    }

    /** True once a PIN exists — the setup flow's "already set up" answer. */
    val kidsLockPinSet: Flow<Boolean> = dataStore.safeData().map { preferences ->
        !preferences[KIDS_LOCK_PIN_HASH_KEY].isNullOrBlank() &&
            !preferences[KIDS_LOCK_SALT_KEY].isNullOrBlank()
    }

    /**
     * Whether Kids Mode is on right now. False until the parent turns it
     * on — a build that never sets a PIN behaves exactly as before.
     * The mode survives a restart by design (a lock that drops on reboot
     * is a suggestion), and only the PIN turns it off.
     */
    // Revyl 3413: distinct — DataStore re-emits the whole preferences
    // map on EVERY edit, and RemoteConfigWatcher writes flags/theme/
    // disclaimer/cap on each 5-minute poll (plus once at startup), so
    // without this the flag "changed" to the same value several times
    // per poll. Every collector paid for it: Browse/Search rebuild
    // their Pager from page 1 on each emission (the "Most available"
    // grid visibly reloaded, skeletons and a new order, mid-scroll),
    // and Home/Detail/Player re-ran their kids-mode reactions. Only a
    // real flip may emit now.
    val kidsModeActive: Flow<Boolean> =
        dataStore.safeData().distinctBoolean(KIDS_MODE_ACTIVE_KEY, default = false)

    /**
     * b3745: synchronous Kids truth once known (null = store has not
     * answered yet this process). Detail may paint its optimistic header
     * on the first frame only when this is known-off (or known-on and the
     * title is kid-appropriate); unknown keeps the async gate.
     */
    @Volatile
    var knownKidsMode: Boolean? = null
        private set

    init {
        ioScope.launch { kidsModeActive.collect { knownKidsMode = it } }
    }

    /**
     * True when a recovery verifier exists — the setup card's "account
     * code recovery is ready" answer. The verifier itself (salt + hash)
     * never leaves this class; no flow exposes it or the code.
     */
    val kidsRecoverySet: Flow<Boolean> = dataStore.safeData().map { preferences ->
        !preferences[KIDS_RECOVERY_HASH_KEY].isNullOrBlank() &&
            !preferences[KIDS_RECOVERY_SALT_KEY].isNullOrBlank()
    }

    /**
     * Set a new PIN (minting a fresh salt), replacing any PIN before it.
     * When an account code is on this device the recovery verifier is
     * (re)minted from it in the same edit — salted hash only. With no
     * account signed in an existing verifier is kept, so a PIN change
     * or a recovery reset never silently drops the parent's recovery.
     */
    suspend fun saveKidsLockPin(pin: String) {
        val salt = java.util.UUID.randomUUID().toString()
        val hash = com.raddstream.app.viewmodel.KidsLock.hashPin(pin, salt)
        val recovery = recoveryVerifierFor(syncKey.first())
        dataStore.edit { preferences ->
            preferences[KIDS_LOCK_SALT_KEY] = salt
            preferences[KIDS_LOCK_PIN_HASH_KEY] = hash
            if (recovery != null) {
                preferences[KIDS_RECOVERY_SALT_KEY] = recovery.first
                preferences[KIDS_RECOVERY_HASH_KEY] = recovery.second
            }
        }
    }

    /** Forget the PIN entirely. Kids Mode, if on, goes off with it. */
    suspend fun clearKidsLockPin() {
        dataStore.edit { preferences ->
            preferences.remove(KIDS_LOCK_SALT_KEY)
            preferences.remove(KIDS_LOCK_PIN_HASH_KEY)
            preferences.remove(KIDS_RECOVERY_SALT_KEY)
            preferences.remove(KIDS_RECOVERY_HASH_KEY)
            preferences.remove(KIDS_AUTH_FAILED_ATTEMPTS_KEY)
            preferences.remove(KIDS_AUTH_LAST_FAILED_AT_KEY)
            preferences.remove(KIDS_MODE_ACTIVE_KEY)
        }
    }

    /** Whether [pin] is the PIN on file. False when no PIN was ever set. */
    suspend fun verifyKidsPin(pin: String): Boolean {
        val salt = kidsLockSalt.first()
        val hash = kidsLockPinHash.first()
        return com.raddstream.app.viewmodel.KidsLock.verifyPin(pin, salt, hash)
    }

    /** A fresh (salt, hash) verifier for [code], or null for no usable code. */
    private fun recoveryVerifierFor(code: String?): Pair<String, String>? {
        val clean = code?.let {
            com.raddstream.app.viewmodel.KidsLock.normalizeRecoveryCode(it)
        } ?: return null
        val salt = java.util.UUID.randomUUID().toString()
        return salt to com.raddstream.app.viewmodel.KidsLock.hashRecoveryCode(clean, salt)
    }

    /**
     * Bring the recovery verifier in line with the account code on this
     * device: mint it when missing (installs that set a PIN before
     * recovery existed, or signed in after setup) and re-mint when the
     * account changed. No-op without a PIN or without an account — and
     * never clears an existing verifier, so signing out cannot strand
     * a parent who still holds the written-down code.
     */
    suspend fun refreshKidsRecoveryVerifier() {
        if (!kidsLockPinSet.first()) return
        val code = syncKey.first()?.let {
            com.raddstream.app.viewmodel.KidsLock.normalizeRecoveryCode(it)
        } ?: return
        val preferences = dataStore.safeData().first()
        val salt = preferences[KIDS_RECOVERY_SALT_KEY]?.takeIf { it.isNotBlank() }
        val hash = preferences[KIDS_RECOVERY_HASH_KEY]?.takeIf { it.isNotBlank() }
        if (com.raddstream.app.viewmodel.KidsLock.verifyRecoveryCode(code, salt, hash)) return
        val recovery = recoveryVerifierFor(code) ?: return
        dataStore.edit { prefs ->
            prefs[KIDS_RECOVERY_SALT_KEY] = recovery.first
            prefs[KIDS_RECOVERY_HASH_KEY] = recovery.second
        }
    }

    /**
     * Whether [code] is the account code behind the recovery verifier.
     * False when no verifier exists — indistinguishable from a wrong
     * code, by design. The entered code is hashed in memory only:
     * never stored, displayed, or logged.
     */
    suspend fun verifyKidsRecoveryCode(code: String): Boolean {
        val preferences = dataStore.safeData().first()
        val salt = preferences[KIDS_RECOVERY_SALT_KEY]?.takeIf { it.isNotBlank() }
        val hash = preferences[KIDS_RECOVERY_HASH_KEY]?.takeIf { it.isNotBlank() }
        return com.raddstream.app.viewmodel.KidsLock.verifyRecoveryCode(code, salt, hash)
    }

    /**
     * The persisted PIN/recovery attempt throttle: (failed attempts,
     * last failure epoch ms). Persisted, not in-memory, so a process
     * death or reboot cannot reset the lockout a guessing child earned.
     */
    suspend fun kidsAuthThrottle(): Pair<Int, Long?> {
        val preferences = dataStore.safeData().first()
        return (preferences[KIDS_AUTH_FAILED_ATTEMPTS_KEY] ?: 0) to
            preferences[KIDS_AUTH_LAST_FAILED_AT_KEY]?.takeIf { it > 0L }
    }

    /** Record one failed PIN or recovery-code guess, returning the new throttle. */
    suspend fun recordKidsAuthFailure(nowMs: Long): Pair<Int, Long?> {
        var updated: Pair<Int, Long?> = 0 to null
        dataStore.edit { preferences ->
            val attempts = (preferences[KIDS_AUTH_FAILED_ATTEMPTS_KEY] ?: 0) + 1
            preferences[KIDS_AUTH_FAILED_ATTEMPTS_KEY] = attempts
            preferences[KIDS_AUTH_LAST_FAILED_AT_KEY] = nowMs
            updated = attempts to nowMs
        }
        return updated
    }

    /** A proved PIN or recovery code clears the throttle. */
    suspend fun clearKidsAuthFailures() {
        dataStore.edit { preferences ->
            preferences.remove(KIDS_AUTH_FAILED_ATTEMPTS_KEY)
            preferences.remove(KIDS_AUTH_LAST_FAILED_AT_KEY)
        }
    }

    /** Turn Kids Mode on or off. The caller proves the PIN first. */
    suspend fun setKidsModeActive(active: Boolean) {
        dataStore.edit { preferences ->
            preferences[KIDS_MODE_ACTIVE_KEY] = active
        }
    }

    /**
     * The VIP payment reference the viewer entered, or null when nothing is awaiting
     * verification. This deployment has no endpoint that receives a transaction id, so
     * the reference is kept HERE — on the device that typed it — and the screen says
     * exactly that. Storing it is not activation: nothing in this app treats a pending
     * reference as a paid account.
     */
    val vipPendingSubmission: Flow<VipPendingSubmission?> = dataStore.safeData().map { preferences ->
        val transactionId = preferences[VIP_PENDING_TID_KEY]?.takeIf { it.isNotBlank() }
            ?: return@map null
        VipPendingSubmission(
            transactionId = transactionId,
            plan = preferences[VIP_PENDING_PLAN_KEY].orEmpty(),
            method = preferences[VIP_PENDING_METHOD_KEY].orEmpty(),
            amountPkr = preferences[VIP_PENDING_AMOUNT_KEY] ?: 0,
            submittedAt = preferences[VIP_PENDING_SUBMITTED_AT_KEY] ?: 0L,
        )
    }

    suspend fun saveVipPendingSubmission(submission: VipPendingSubmission) {
        val tid = submission.transactionId.trim()
        if (tid.isEmpty()) return
        dataStore.edit { preferences ->
            preferences[VIP_PENDING_TID_KEY] = tid
            preferences[VIP_PENDING_PLAN_KEY] = submission.plan
            preferences[VIP_PENDING_METHOD_KEY] = submission.method
            preferences[VIP_PENDING_AMOUNT_KEY] = submission.amountPkr
            preferences[VIP_PENDING_SUBMITTED_AT_KEY] = submission.submittedAt
        }
    }

    suspend fun clearVipPendingSubmission() {
        dataStore.edit { preferences ->
            preferences.remove(VIP_PENDING_TID_KEY)
            preferences.remove(VIP_PENDING_PLAN_KEY)
            preferences.remove(VIP_PENDING_METHOD_KEY)
            preferences.remove(VIP_PENDING_AMOUNT_KEY)
            preferences.remove(VIP_PENDING_SUBMITTED_AT_KEY)
        }
    }

    /**
     * When the current rewarded-ad VIP pass lapses, in epoch milliseconds; `0` means
     * no pass has ever been granted. Stored here rather than in a ViewModel because a
     * reward the app forgets on process death would be a reward the viewer did not get.
     */
    val rewardedVipExpiresAt: Flow<Long> = dataStore.safeData().map { preferences ->
        preferences[REWARDED_VIP_EXPIRES_AT_KEY] ?: 0L
    }

    /**
     * Grant [hours] of VIP for watching a rewarded ad.
     *
     * A second grant while a pass is still live extends it from its current expiry
     * instead of truncating the remaining time. The value is a wall-clock instant so
     * it survives a reboot; it is private app state, not a server entitlement, and the
     * screen says so rather than implying a paid membership.
     */
    suspend fun grantRewardedVip(hours: Int = DEFAULT_REWARDED_VIP_HOURS) {
        val safeHours = hours.coerceIn(1, MAX_REWARDED_VIP_HOURS)
        val addedMs = safeHours * 60L * 60_000L
        dataStore.edit { preferences ->
            val now = TrustedClock.nowMs()
            val current = preferences[REWARDED_VIP_EXPIRES_AT_KEY] ?: 0L
            preferences[REWARDED_VIP_EXPIRES_AT_KEY] = maxOf(now, current) + addedMs
        }
    }

    /** Whether a rewarded-ad pass is live right now. Suspends while DataStore loads. */
    suspend fun isRewardedVipActive(): Boolean =
        rewardedVipExpiresAt.first() > TrustedClock.nowMs()

    companion object {
        private val SERVER_URL_KEY = stringPreferencesKey("server_url")
        private val AUDIO_BOOST_LEVEL_KEY = floatPreferencesKey("audio_boost_level")
        private val EQ_STATE_KEY = stringPreferencesKey("player_eq_state")
        private val PREFERRED_AUDIO_LANGUAGE_KEY = stringPreferencesKey("preferred_audio_language")
        private val USER_REGION_KEY = stringPreferencesKey("user_region")
        private val REGION_RECORDED_KEY = booleanPreferencesKey("region_choice_recorded")
        private val LAN_SHARE_ENABLED_KEY = booleanPreferencesKey("lan_share_enabled")
        private val MAINTENANCE_MODE_KEY = booleanPreferencesKey("maintenance_mode")
        private val FEATURE_DOWNLOADS_KEY = booleanPreferencesKey("feature_downloads")
        private val FEATURE_SHARING_KEY = booleanPreferencesKey("feature_sharing")
        private val FEATURE_SEARCH_KEY = booleanPreferencesKey("feature_search")
        private val FEATURE_PURE_CINEMA_KEY = booleanPreferencesKey("feature_pure_cinema")
        private val FEATURE_QUALITY_GATE_KEY = booleanPreferencesKey("feature_quality_gate")
        private val FEATURE_ADS_KEY = booleanPreferencesKey("feature_ads")
        private val PROBE_ENABLED_KEY = booleanPreferencesKey("probe_enabled")
        private val PROBE_FREQUENCY_KEY = stringPreferencesKey("probe_frequency")
        private val PROBE_BATCH_SIZE_KEY = intPreferencesKey("probe_batch_size")
        private val PROBE_DAILY_CAP_KEY = intPreferencesKey("probe_daily_cap")
        private val PROBE_ASSIGN_POLICY_KEY = stringPreferencesKey("probe_assign_policy")
        private val PROBE_ASSIGN_TARGET_KEY = stringPreferencesKey("probe_assign_target")
        private val PROBE_MIN_RECHECK_KEY = intPreferencesKey("probe_min_recheck_interval")
        private val PROBE_USER_ENABLED_KEY = booleanPreferencesKey("probe_user_enabled")
        private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        private val DISCLAIMER_TEXT_KEY = stringPreferencesKey("disclaimer_text")
        private val DISCLAIMER_VERSION_KEY = intPreferencesKey("disclaimer_version")
        private val DISCLAIMER_EMAIL_KEY = stringPreferencesKey("disclaimer_email")
        // 1-22: these three are internal (not private) so
        // ServerSettingsCorruptionTest can reference the exact keys instead
        // of duplicating their names — a renamed key must fail the test
        // at compile time, not silently test the old name.
        internal val DISCLAIMER_SEEN_VERSION_KEY = intPreferencesKey("disclaimer_seen_version")
        internal val ANALYTICS_CONSENT_KEY = stringPreferencesKey("analytics_consent")

        /**
         * Frame-audit O1: the gap before a skipped totals dialog may ask
         * again — three days, so a "Skip for now" never returns on the
         * next launch, warm start, or same-day revisit.
         */
        const val ANALYTICS_SKIP_REASK_DELAY_MS = 3L * 24 * 60 * 60 * 1000
        internal val ANALYTICS_CONSENT_SKIPPED_AT_KEY = longPreferencesKey("analytics_consent_skipped_at")
        internal val ANALYTICS_CONSENT_GRANTED_AT_KEY = longPreferencesKey("analytics_consent_granted_at")
        private val INSTALL_UUID_KEY = stringPreferencesKey("install_uuid")
        private val FREE_QUALITY_CAP_KEY = stringPreferencesKey("free_quality_cap")
        private val THEME_ACCENT_KEY = stringPreferencesKey("theme_accent")
        private val THEME_DYNAMIC_COLOR_KEY = booleanPreferencesKey("theme_dynamic_color")
        private val THEME_HERO_AUTOPLAY_KEY = booleanPreferencesKey("theme_hero_autoplay")
        private val THEME_HERO_INTERVAL_S_KEY = intPreferencesKey("theme_hero_interval_s")
        private val THEME_HERO_MAX_KEY = intPreferencesKey("theme_hero_max")
        private val PANEL_SEEK_SECONDS_KEY = intPreferencesKey("panel_seek_seconds")
        private val PANEL_SUBTITLE_SP_KEY = intPreferencesKey("panel_subtitle_size_sp")
        private val PANEL_RAIL_CARDS_KEY = intPreferencesKey("panel_rail_cards")
        private val PANEL_SUGGEST_KEY = intPreferencesKey("panel_search_suggestions")
        private val PANEL_ADULT_GATE_KEY = booleanPreferencesKey("panel_adult_gate")
        private val PANEL_EXT_SUBS_KEY = booleanPreferencesKey("panel_external_subs")
        private val PANEL_WIFI_DL_KEY = booleanPreferencesKey("panel_download_wifi_only")
        private val PANEL_DEFAULT_REGION_KEY = stringPreferencesKey("panel_default_region")
        private val PANEL_DEFAULT_AUDIO_KEY = stringPreferencesKey("panel_default_audio_language")
        private val PANEL_DEFAULT_SUBTITLE_KEY = stringPreferencesKey("panel_default_subtitle_language")
        private val PANEL_SUBTITLE_DEFAULT_ON_KEY = booleanPreferencesKey("panel_subtitle_default_on")
        private val PANEL_STALL_SWITCH_KEY = intPreferencesKey("panel_stall_switch_s")
        private val PANEL_FIRST_FRAME_KEY = intPreferencesKey("panel_first_frame_timeout_s")
        private val PANEL_AUTOPLAY_NEXT_KEY = booleanPreferencesKey("panel_autoplay_next")
        private val PANEL_POLL_S_KEY = intPreferencesKey("panel_config_poll_s")
        private val PANEL_REGION_ORDER_KEY = stringPreferencesKey("panel_region_order")
        private val PANEL_CATALOG_PAGE_SIZE_KEY = intPreferencesKey("panel_catalog_page_size")
        private val PANEL_RACE_HOSTS_KEY = intPreferencesKey("panel_race_hosts")
        private val PANEL_DOWNLOAD_PARTS_MAX_KEY = intPreferencesKey("panel_download_parts_max")
        private val PANEL_DOWNLOAD_CHUNK_MB_KEY = intPreferencesKey("panel_download_chunk_mb")
        private val PANEL_MAX_PARALLEL_DOWNLOADS_KEY = intPreferencesKey("panel_max_parallel_downloads")
        private val PANEL_SEARCH_MIN_CHARS_KEY = intPreferencesKey("panel_search_min_chars")
        private val PANEL_SEARCH_RESULT_LIMIT_KEY = intPreferencesKey("panel_search_result_limit")
        private val PANEL_AD_PREROLL_GAP_MIN_KEY = intPreferencesKey("panel_ad_preroll_gap_min")
        private val PANEL_AD_NATIVE_EVERY_KEY = intPreferencesKey("panel_ad_native_every_posters")
        private val PANEL_AD_DAILY_CAP_KEY = intPreferencesKey("panel_ad_daily_cap")
        private val PANEL_REWARDED_VIP_HOURS_KEY = intPreferencesKey("panel_rewarded_vip_hours")
        private val PANEL_SPEED_MAX_KEY = floatPreferencesKey("panel_speed_max")
        private val PANEL_DOWNLOAD_DEFAULT_QUALITY_KEY = stringPreferencesKey("panel_download_default_quality")
        private val PANEL_SEARCH_PERSONS_KEY = booleanPreferencesKey("panel_search_persons_enabled")
        private val PANEL_PLAY_ENABLED_KEY = booleanPreferencesKey("panel_play_enabled")
        private val PANEL_DOWNLOADS_ENABLED_KEY = booleanPreferencesKey("panel_downloads_enabled")
        private val PANEL_HOME_ORDER_KEY = stringPreferencesKey("panel_home_section_order")
        private val PANEL_PREMIUM_MODES_KEY = stringPreferencesKey("panel_premium_access_modes")
        private val PANEL_AUDIO_BOOST_MAX_KEY = intPreferencesKey("panel_audio_boost_max_pct")
        private val PANEL_VIDEO_ENHANCE_KEY = intPreferencesKey("panel_video_enhance_default")
        private val PANEL_SUBTITLE_STYLE_KEY = intPreferencesKey("panel_subtitle_style_default")
        private val PANEL_PREWARM_NEXT_KEY = booleanPreferencesKey("panel_prewarm_next_enabled")
        private val PANEL_FRAME_FREEZE_DECODER_KEY =
            booleanPreferencesKey("panel_frame_freeze_decoder_fallback_enabled")
        private val PANEL_PREWARM_COUNT_KEY = intPreferencesKey("panel_prewarm_count")
        private val PANEL_DL_CAP_FREE_KEY = intPreferencesKey("panel_download_quality_cap_free")
        private val PANEL_FUTURE_GATES_KEY = stringPreferencesKey("panel_future_gates_enabled")
        private val PANEL_DESIGN_KEY = stringPreferencesKey("panel_app_design_tokens")
        private val PANEL_DESIGN_PENDING_KEY = stringPreferencesKey("panel_app_design_pending")
        private val PANEL_DESIGN_BACKUP_KEY = stringPreferencesKey("panel_app_design_backup")
        private val INSTALL_KEY = stringPreferencesKey("config_install_key")
        private val TEST_DEVICE_REGISTERED_KEY =
            booleanPreferencesKey("test_device_registered")
        private val DESIGN_BOOT_VER_KEY = intPreferencesKey("panel_design_boot_ver")
        private val DESIGN_BOOT_COUNT_KEY = intPreferencesKey("panel_design_boot_count")
        private val DESIGN_STABLE_VER_KEY = intPreferencesKey("panel_design_stable_ver")
        private val DESIGN_BOOT_FP_KEY =
            stringPreferencesKey("panel_design_boot_fp")
        private val DESIGN_STABLE_FP_KEY =
            stringPreferencesKey("panel_design_stable_fp")
        private val DESIGN_QUARANTINE_FP_KEY =
            stringPreferencesKey("panel_design_quarantine_fp")
        private val VIP_ACTIVE_KEY = booleanPreferencesKey("vip_active")
        private val VIP_UNTIL_KEY = doublePreferencesKey("vip_until")
        private val VIP_PENDING_CLAIM_KEY = booleanPreferencesKey("vip_pending_claim")
        private val VIP_CANCELLED_AT_KEY = doublePreferencesKey("vip_cancelled_at")
        private val VIP_PENDING_CANCEL_KEY = booleanPreferencesKey("vip_pending_cancel")
        private val VIP_PENDING_CANCEL_REASON_KEY = stringPreferencesKey("vip_pending_cancel_reason")
        private val SYNC_KEY_KEY = stringPreferencesKey("sync_key")
        private val TRIAL_SECONDS_REMAINING_KEY = doublePreferencesKey("trial_seconds_remaining")
        private val TRIAL_RECORDED_AT_MS_KEY = longPreferencesKey("trial_recorded_at_ms")
        private val TRIAL_KEY_UNSEEN_KEY = booleanPreferencesKey("trial_key_unseen")
        private val TRIAL_NOTE_DISMISSED_KEY = booleanPreferencesKey("trial_note_dismissed")
        private val DISMISSED_UPDATE_VERSION_KEY =
            androidx.datastore.preferences.core.intPreferencesKey(
                "dismissed_update_version")
        private val HOME_CACHE_JSON_KEY = stringPreferencesKey("home_cache_json")
        private val FIRST_BROWSE_DONE_KEY = booleanPreferencesKey("first_browse_done")
        private val RESUME_IDENTITY_PURGE_DONE_KEY =
            booleanPreferencesKey("resume_identity_purge_v2_done")
        private val AUTOPLAY_NEXT_KEY = booleanPreferencesKey("player_autoplay_next")
        private val AUTO_PIP_KEY = booleanPreferencesKey("player_auto_pip")
        private val AUTOPLAY_PREVIEWS_KEY = booleanPreferencesKey("player_autoplay_previews")
        private val AUTOPLAY_PREVIEWS_V2_KEY = booleanPreferencesKey("player_autoplay_previews_v2")
        private val DEFAULT_QUALITY_KEY = stringPreferencesKey("player_default_quality")
        private val QUALITY_MODE_KEY = stringPreferencesKey("player_quality_mode")
        private val PLAYBACK_SPEED_KEY = floatPreferencesKey("player_playback_speed")
        private val ASPECT_MODE_KEY = stringPreferencesKey("player_aspect_mode")
        private val EXTERNAL_SUBTITLE_KEY = stringPreferencesKey("player_external_subtitle")
        private val ASPECT_MODES = setOf("FIT", "FILL", "ZOOM", "FIXED_WIDTH", "FIXED_HEIGHT")
        private val ACCOUNT_LABEL_KEY = stringPreferencesKey("account_label")
        private val SEARCH_RECENTS_KEY = stringPreferencesKey("search_recents")
        private val SAVED_SEARCH_FILTERS_KEY = stringPreferencesKey("saved_search_filters")
        private val IMAGE_QUALITY_KEY = stringPreferencesKey("image_quality")
        private val MOBILE_DATA_KEY = booleanPreferencesKey("mobile_data_allowed")
        private val DATA_SAVER_KEY = booleanPreferencesKey("data_saver")
        private val WIFI_ONLY_DOWNLOADS_KEY = booleanPreferencesKey("wifi_only_downloads")
        private val DATA_USAGE_STREAMED_BYTES_KEY = longPreferencesKey("data_usage_streamed_bytes")
        private val DATA_USAGE_DOWNLOADED_BYTES_KEY = longPreferencesKey("data_usage_downloaded_bytes")
        private val DEFERRED_DOWNLOADS_KEY = stringSetPreferencesKey("deferred_downloads")
        private val AUTO_DELETE_WATCHED_KEY = booleanPreferencesKey("auto_delete_watched")
        private val SMART_DOWNLOADS_KEY = booleanPreferencesKey("smart_downloads")
        private val SMART_DOWNLOAD_SCHEDULE_KEY =
            booleanPreferencesKey("smart_download_schedule")
        private val SMART_DOWNLOAD_SCHEDULE_START_KEY =
            intPreferencesKey("smart_download_schedule_start")
        private val SMART_DOWNLOAD_SCHEDULE_END_KEY =
            intPreferencesKey("smart_download_schedule_end")
        /** REA #5: the Downloads For You budget in whole gigabytes (default 2). */
        private val DOWNLOADS_FOR_YOU_CAP_GB_KEY = intPreferencesKey("downloads_for_you_cap_gb")
        /** REA #5: the default budget, and the middle of the 1 / 2 / 5 GB options. */
        const val DOWNLOADS_FOR_YOU_CAP_DEFAULT_GB = 2
        /** The budgets Settings offers — the only values the store holds. */
        private val DOWNLOADS_FOR_YOU_CAP_OPTIONS = setOf(1, 2, 5)
        /** The default-quality rungs Settings offers. */
        private val DEFAULT_QUALITY_BANDS = setOf("auto", "480p", "720p", "1080p", "2160p")
        private val KEEP_TTL_KEY = intPreferencesKey("keep_ttl_hours")
        private val PREFERRED_SUBTITLE_LANGUAGE_KEY = stringPreferencesKey("preferred_subtitle_language")
        private val SUBTITLE_SIZE_KEY = intPreferencesKey("subtitle_size_percent")
        private val SUBTITLE_BOTTOM_FRACTION_KEY = floatPreferencesKey("subtitle_bottom_fraction")
        private val SUBTITLE_BOLD_KEY = booleanPreferencesKey("subtitle_bold")
        private val SUBTITLE_BACKGROUND_KEY = booleanPreferencesKey("subtitle_text_background")
        private val SUBTITLE_COLOUR_KEY = stringPreferencesKey("subtitle_colour")
        private val SUBTITLE_FONT_KEY = stringPreferencesKey("subtitle_font")
        private val SUBTITLE_EDGE_KEY = stringPreferencesKey("subtitle_edge")
        private val SUBTITLE_EMBEDDED_STYLES_KEY = booleanPreferencesKey("subtitle_embedded_styles")
        private val DYNAMIC_COLOR_KEY = booleanPreferencesKey("dynamic_color")
        private val VIEW_MODE_KEY = stringPreferencesKey("view_mode")
        private val DECODER_MODE_KEY = stringPreferencesKey("player_decoder_mode")
        private val KIDS_LOCK_PIN_HASH_KEY = stringPreferencesKey("kids_lock_pin_hash")
        private val KIDS_LOCK_SALT_KEY = stringPreferencesKey("kids_lock_salt")
        private val KIDS_MODE_ACTIVE_KEY = booleanPreferencesKey("kids_mode_active")
        private val KIDS_RECOVERY_SALT_KEY = stringPreferencesKey("kids_recovery_salt")
        private val KIDS_RECOVERY_HASH_KEY = stringPreferencesKey("kids_recovery_hash")
        private val KIDS_AUTH_FAILED_ATTEMPTS_KEY = intPreferencesKey("kids_auth_failed_attempts")
        private val KIDS_AUTH_LAST_FAILED_AT_KEY = longPreferencesKey("kids_auth_last_failed_at")
        private val VIP_PENDING_TID_KEY = stringPreferencesKey("vip_pending_tid")
        private val VIP_PENDING_PLAN_KEY = stringPreferencesKey("vip_pending_plan")
        private val VIP_PENDING_METHOD_KEY = stringPreferencesKey("vip_pending_method")
        private val VIP_PENDING_AMOUNT_KEY = intPreferencesKey("vip_pending_amount")
        private val VIP_PENDING_SUBMITTED_AT_KEY = longPreferencesKey("vip_pending_submitted_at")
        private val REWARDED_VIP_EXPIRES_AT_KEY = longPreferencesKey("rewarded_vip_expires_at")
        private val HOST_ISOLATION_GENERATION_APPLIED_KEY =
            stringPreferencesKey("host_isolation_generation_applied")
        private val HOST_ISOLATION_PURGE_PENDING_KEY =
            stringPreferencesKey("host_isolation_purge_pending")

        /** AudioBoost's own anchor and ceiling, restated here as the storage contract. */
        const val DEFAULT_AUDIO_BOOST = 1f
        const val MAX_AUDIO_BOOST = 2f

        /** The storage contract for the rows above; the UI types map onto these. */
        const val DEFAULT_IMAGE_QUALITY = "AUTO"
        const val KEEP_TTL_HOURS_3 = 3
        const val KEEP_TTL_HOURS_6 = 6
        const val DEFAULT_KEEP_TTL_HOURS = KEEP_TTL_HOURS_3
        const val SUBTITLE_OFF = "Off"

        /** The rewarded pass the screen offers: four hours, and no single grant over a day. */
        const val DEFAULT_REWARDED_VIP_HOURS = 4
        const val MAX_REWARDED_VIP_HOURS = 24

        /** [com.raddstream.app.player.ViewMode] enum names — the storage contract for the row above. */
        const val VIEW_MODE_STANDARD = "STANDARD"
        const val VIEW_MODE_PURE_CINEMA = "PURE_CINEMA"
        const val DEFAULT_VIEW_MODE = VIEW_MODE_STANDARD

        /** [com.raddstream.app.player.DecoderMode] enum names — the storage contract for the row above. */
        const val DECODER_MODE_HARDWARE = "HARDWARE"
        const val DECODER_MODE_HARDWARE_PLUS = "HARDWARE_PLUS"
        // Legacy only: never written, reads back as HARDWARE.
        const val DECODER_MODE_SOFTWARE = "SOFTWARE"
        const val DEFAULT_DECODER_MODE = DECODER_MODE_HARDWARE
    }
}

/**
 * One transaction reference awaiting the operator's confirmation, as it is stored on the
 * device. [plan] is the storage name of the chosen VIP plan and [amountPkr] is what the
 * screen quoted when the reference was entered — kept together so a later price change
 * cannot silently restate what the viewer says they paid. [method] is what makes the draft
 * resubmittable: each payment method has its own reference shape on the server, so a draft
 * that forgot which one it was filed under could only ever be refused.
 */
data class VipPendingSubmission(
    val transactionId: String,
    val plan: String,
    val method: String,
    val amountPkr: Int,
    val submittedAt: Long,
)

/** How many searches the rail remembers; also the cap enforced on every write. */
internal const val SEARCH_RECENTS_MAX = 20

/**
 * The field separator for the stored recents string. U+001F (unit separator) is not
 * typeable on any keyboard and is stripped from every query before writing, so a stored
 * list always round-trips to exactly the queries that produced it.
 */
private const val SEARCH_RECENTS_SEPARATOR = "\u001F"

/**
 * SE-2 (round 2): the separator between whole encoded saved filters in the
 * stored string. U+001F, the same separator the recents use — an encoded
 * filter never contains it (its fields are U+001E-separated), so a stored
 * list always round-trips to exactly the filters that produced it.
 */
private const val SAVED_SEARCH_FILTERS_SEPARATOR = "\u001F"

/** Trim, drop blanks, strip the separator, dedupe (newest wins), and cap the list. */
internal fun normalizeSearchRecents(values: List<String>): List<String> {
    val cleaned = values.asSequence()
        .map { raw -> raw.filterNot { it == SEARCH_RECENTS_SEPARATOR[0] }.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()
    // 3856 cleanup: typing prefixes recorded by older builds (B, Ba,
    // Ban…) are dropped — an entry that is a strict prefix of a NEWER
    // entry (list is newest-first) was typed on the way to it, never
    // submitted. A shorter search submitted AFTER the longer one is
    // newer, so it is kept; real short searches ("Up") with no newer
    // longer match are untouched.
    return cleaned.filterIndexed { index, entry ->
        cleaned.take(index).none { newer ->
            newer.length > entry.length && newer.startsWith(entry, ignoreCase = true)
        }
    }.take(SEARCH_RECENTS_MAX)
}

internal fun decodeSearchRecents(raw: String?): List<String> {
    if (raw.isNullOrEmpty()) return emptyList()
    return normalizeSearchRecents(raw.split(SEARCH_RECENTS_SEPARATOR))
}

/** The look a first install ships, and the answer for every key this build never wrote. */
internal val DEFAULT_SUBTITLE_STYLE = SubtitleUiSettings()

/**
 * The stored subtitle keys as one style. Every absent, unreadable, or out-of-range value falls
 * back to [DEFAULT_SUBTITLE_STYLE] rather than to a guess, and the result is clamped, so a
 * number an older build could have written still arrives as something both render paths accept.
 */
internal fun subtitleStyleOf(
    sizePercent: Int?,
    bottomFraction: Float?,
    bold: Boolean?,
    textBackground: Boolean?,
    colour: String?,
    font: String? = null,
    edge: String? = null,
    useEmbeddedStyles: Boolean? = null,
): SubtitleUiSettings = SubtitleUiSettings(
    sizePercent = sizePercent ?: DEFAULT_SUBTITLE_STYLE.sizePercent,
    bottomFraction = bottomFraction?.takeIf { it.isFinite() } ?: DEFAULT_SUBTITLE_STYLE.bottomFraction,
    bold = bold ?: DEFAULT_SUBTITLE_STYLE.bold,
    textBackground = textBackground ?: DEFAULT_SUBTITLE_STYLE.textBackground,
    colour = SubtitleColor.fromWire(colour),
    font = SubtitleFont.fromWire(font),
    edge = SubtitleEdge.fromWire(edge),
    useEmbeddedStyles = useEmbeddedStyles ?: DEFAULT_SUBTITLE_STYLE.useEmbeddedStyles,
).clamped()
