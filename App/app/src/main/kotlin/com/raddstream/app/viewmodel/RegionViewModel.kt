package com.raddstream.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.data.RegionChoices
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.data.UserRegion
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The region the viewer is looking at, plus whether its save is still in flight. */
data class RegionUiState(
    val selectedId: String = UserRegion.DEFAULT,
    /** Cards in panel region_order; shipped order when panel says nothing. */
    val choices: List<com.raddstream.app.data.RegionChoice> = RegionChoices.ALL,
    val isSaving: Boolean = false,
    /**
     * Set only by a write that actually threw. The screen owns the sentence; this carries the
     * fact — the exception's own text names internals a viewer has no use for.
     */
    val saveFailed: Boolean = false,
)

/**
 * The first-run content preference.
 *
 * Choosing writes one atomic record: the region, the audio/subtitle defaults that region
 * implies, and the fact that the question was answered. It is deliberately the only place
 * that sets `region_choice_recorded` — a default that could not be told apart from an answer
 * would send every returning viewer back through this screen.
 *
 * The stored region is read once, at construction, rather than continuously: this screen
 * lets a viewer tap a card before anything is saved, and an echo of the old stored value
 * would silently undo the tap they just made.
 */
@HiltViewModel
class RegionViewModel @Inject constructor(
    private val settingsRepository: ServerSettingsRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(RegionUiState())
    val uiState = _ui.asStateFlow()

    // 3694 onboarding: a tap made before the stored value lands must
    // win — the async init read used to flip East Asian/International
    // back to the stored Desi, and Done then saved the wrong region.
    private var userTouched = false
    private var recorded: Boolean? = null
    private var saved = false

    // R0014: one exit only, whichever button wins. Double Done/Skip
    // latch through isSaving/saved and double Back through
    // backInFlight, but Done-then-Back (Settings entrance) still
    // fired onContinue from Back and again when the save landed,
    // popping two screens past Settings. Back now waits out a save
    // in flight (the one tap finishes), and a save that lands after
    // Back already left never fires a second exit. exitFired latches
    // only when the screen really leaves, so a failed first-run
    // save can still retry by Back.
    private var exitFired = false
    private var backInFlight = false

    private val initJob: Job

    init {
        initJob = viewModelScope.launch {
            recorded = runCatching {
                settingsRepository.regionChoiceRecorded.first()
            }.getOrDefault(true)
            val panel = runCatching { settingsRepository.panelControl.first() }.getOrNull()
            if (panel != null) {
                _ui.update {
                    it.copy(choices = com.raddstream.app.data.PanelControlPolicy
                        .orderedRegions(panel.regionOrder))
                }
            }
            val stored = runCatching { settingsRepository.userRegion.first() }.getOrNull()
            if (!userTouched && stored != null) {
                _ui.update { it.copy(selectedId = UserRegion.normalize(stored)) }
            }
        }
    }

    fun select(id: String) {
        // R0014: once Done/Skip is saving (or the screen has left),
        // a late card tap must not change the answer being saved.
        if (_ui.value.isSaving || exitFired) return
        // Unknown id is ignored, never silently rewritten to Desi.
        val clean = id.trim().lowercase()
        if (clean !in UserRegion.ALL) return
        userTouched = true
        _ui.update { it.copy(selectedId = clean, saveFailed = false) }
    }

    /**
     * Back arrow. From Settings (choice already recorded) it just
     * leaves. On first run it records the default like Skip —
     * otherwise backing out left the question unanswered and
     * onboarding reappeared on every cold start.
     */
    fun onBack(onContinue: () -> Unit) {
        // R0014: Done/Skip already tapped wins — Back during the
        // save must not leave first and let the save leave again.
        if (exitFired || backInFlight || _ui.value.isSaving || saved) return
        backInFlight = true
        // Onboarding audit: recorded is null until the init read lands, and
        // null used to read as "already answered" - a fast Back on first
        // run left the question unanswered and onboarding returned on
        // every cold start. Wait for the read, then decide.
        viewModelScope.launch {
            initJob.join()
            backInFlight = false
            if (recorded == false) {
                skip(onContinue)
            } else if (!exitFired) {
                exitFired = true
                onContinue()
            }
        }
    }

    /**
     * Skip the question: the default is saved exactly as if it had been picked, so a
     * viewer who does not want to choose is never stuck at this screen — the choice
     * is a convenience, never a door (Session 121, P-24).
     */
    fun skip(onSaved: () -> Unit) {
        select(UserRegion.DEFAULT)
        saveAndContinue(onSaved, forceChoice = true)
    }

    /** The card's own words about what picking it does — never re-invented by the caller. */
    fun choiceFor(id: String) = RegionChoices.byId(id)

    /**
     * Save the answer, then go. A DataStore write can fail — a full disk, a corrupted preferences
     * file, a process killed mid-edit — and this call is the only place that sets
     * `region_choice_recorded`, so a swallowed failure would leave the screen reporting a success
     * that storage never got. The caller is invoked only when the write returned.
     */
    fun saveAndContinue(onSaved: () -> Unit, forceChoice: Boolean = false) {
        if (_ui.value.isSaving || saved || exitFired) return
        // R0014: the answer is the one on screen at the Done tap.
        // Only an untouched screen waits for the stored choice to
        // land (Settings entrance), so it saves that, not the default.
        val tappedChoice = if (userTouched || forceChoice) {
            RegionChoices.byId(_ui.value.selectedId)
        } else {
            null
        }
        _ui.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            if (tappedChoice == null) initJob.join()
            val choice = tappedChoice ?: RegionChoices.byId(_ui.value.selectedId)
            val stored = runCatching {
                settingsRepository.saveRegionChoice(
                    region = choice.id,
                    audioLanguage = choice.audioLanguage,
                    subtitleLanguage = choice.subtitleLanguage,
                )
            }
            _ui.update { it.copy(isSaving = false, saveFailed = stored.isFailure) }
            if (stored.isSuccess) {
                saved = true
                recorded = true
                // R0014: Back may have left while this save was in
                // flight (Back tapped first) — leave once only.
                if (!exitFired) {
                    exitFired = true
                    onSaved()
                }
            }
        }
    }

    /**
     * Skip the question: keep the shipped default and record the answer through the same
     * save path as tapping a card, so the screen never reappears. Skipping is not "no
     * choice" — it is the default choice, written like any other. A card tapped before
     * Skip is undone by it; that is what the button promises.
     */
}
