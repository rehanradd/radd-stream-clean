package com.raddstream.app.viewmodel

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.raddstream.app.R
import com.raddstream.app.network.models.Person
import com.raddstream.app.network.models.PersonWork
import com.raddstream.app.network.models.Post
import com.raddstream.app.network.models.listKey
import com.raddstream.app.data.FollowedPeopleStore
import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.repository.CatalogRepository
import com.raddstream.app.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * What the Actor screen knows about the person lookup itself, apart
 * from the works list. A 404 from `/api/v1/person` is [NotFound] — the
 * server knows nobody by that name, so the screen shows an initials
 * circle and the works for the raw name, never a wrong photo. Any other
 * failure (503 outage, no key server-side, network) is [Unavailable]:
 * the same header, plus the "details unavailable" line.
 */
enum class PersonState { Loading, Found, NotFound, Unavailable }

/**
 * The actor name as the nav argument actually carries it (3496).
 * Navigation percent-decodes the path segment on the way in, so a
 * current route arrives as the plain name ("Noriaki Sugiyama") and
 * passes through. Two older shapes still decode: an escape still
 * visible ("%20" — a route that was never decoded), and the legacy
 * form-encoded route ("Noriaki+Sugiyama", from when the route codec
 * used URLEncoder's '+' for a space) sitting in saved state. The
 * plus rewrite only fires when no real space is present, and parsed
 * cast names hold no '+' anyway (see `parseCastNames`), so a name
 * that genuinely carries both keeps its plus.
 */
internal fun actorNameFromNavArg(raw: String): String = when {
    '%' in raw -> Screen.Actor.decode(raw)
    '+' in raw && ' ' !in raw -> raw.replace('+', ' ')
    else -> raw
}

/**
 * Actor screen state. [rawName] is the scraped cast string from the
 * detail row; [canonicalName] is TMDb's name for the same person once
 * the lookup lands, and it is what the works search uses — a short raw
 * name is noisy server-side (`q=Dina` matches 601 works), while the
 * canonical name is the person, not the string.
 */
data class ActorUiState(
    val rawName: String = "",
    val canonicalName: String? = null,
    val person: Person? = null,
    val personState: PersonState = PersonState.Loading,
    val works: List<Post> = emptyList(),
    /** 3902: post id -> credit line ("Actor · Aditya", "Director"). */
    val workRoles: Map<Int, String> = emptyMap(),
    val worksLoading: Boolean = true,
    val worksError: Boolean = false,
    val kidsMode: Boolean = false,
    val followed: Boolean = false,
) {
    /** Kids: an actor's filmography is a catalog list like any other —
     *  only kid-appropriate works paint (cast tap must not leak adult). */
    val visibleWorks: List<Post>
        get() {
            // Filmography honesty (MovieBox flaw rejected): the same
            // work once — language/season variants and duplicate
            // search rows never inflate the count or repeat posters.
            val deduped = works.distinctBy { if (it.id > 0) "id:${it.id}" else it.listKey }
            return if (!kidsMode) deduped else deduped.filter { KidsLock.isKidAppropriate(it) }
        }
}

/**
 * One actor: their TMDb photo + bio from `GET /api/v1/person`, then
 * their titles on this server from the existing posts search. The
 * person lookup runs first because the works query wants the canonical
 * name; the works load runs even when the lookup fails, so a tap on a
 * name TMDb never heard of still lands on that name's titles instead
 * of an error screen.
 */

/**
 * 3902: one credit line for a work; character only for acting. Pure —
 * the role words are fed in from resources by the ViewModel, so this
 * helper owns no English of its own.
 */
internal fun personWorkRoleLabel(
    work: PersonWork,
    actorLabel: String,
    directorLabel: String,
): String {
    val role = when (work.role?.trim()?.lowercase()) {
        "actor", "actress", "cast" -> actorLabel
        "director" -> directorLabel
        null, "" -> null
        else -> work.role.trim().replaceFirstChar { it.uppercase() }
    }
    val character = work.character?.trim()?.takeIf { it.isNotEmpty() }
    return listOfNotNull(role, character).joinToString(" · ")
}

/**
 * 3902: person-endpoint works as catalog posts, one per title (a
 * person credited twice on one title keeps both role words), newest
 * first, current title included — the endpoint is the catalog truth,
 * so no noisy name search decides this list. Pure.
 */
internal fun personWorksToPosts(
    works: List<PersonWork>,
    actorLabel: String,
    directorLabel: String,
): Pair<List<Post>, Map<Int, String>> {
    val byId = LinkedHashMap<Int, PersonWork>()
    val roles = LinkedHashMap<Int, MutableList<String>>()
    for (w in works) {
        if (w.titleId <= 0 || w.title.isBlank()) continue
        // Lane 9 proven-only: a work the server marked unproven never
        // paints here (its detail 404s); a pre-proof server sends no
        // truth field and keeps the old behaviour.
        if (!w.isProvenWork) continue
        byId.putIfAbsent(w.titleId, w)
        personWorkRoleLabel(w, actorLabel, directorLabel).takeIf { it.isNotEmpty() }
            ?.let { label -> roles.getOrPut(w.titleId) { mutableListOf() }.let { if (label !in it) it.add(label) } }
    }
    val posts = byId.values
        .sortedWith(compareByDescending<PersonWork> { it.year ?: 0 }.thenBy { it.title.lowercase() })
        .map { w ->
            Post(
                id = w.titleId, title = w.title, cleanTitle = w.title,
                year = w.year, posterUrl = w.posterUrl,
                contentType = when (w.type?.lowercase()) {
                    "anime" -> "series"; "series", "tv" -> "series"; else -> "movie"
                },
                isAnimated = w.type?.lowercase() == "anime",
                workRef = w.workRef,
                imdbRating = w.rating?.takeIf { it > 0 }?.toString(),
                // Proven quality only — never the claimed label.
                bestQuality = w.bestQualityProven?.takeIf { it.isNotBlank() },
            )
        }
    return posts to roles.mapValues { it.value.joinToString(" · ") }
}

@HiltViewModel
class ActorViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    savedStateHandle: SavedStateHandle,
    private val catalogRepository: CatalogRepository,
    private val settingsRepository: ServerSettingsRepository,
    private val followedPeople: FollowedPeopleStore,
) : ViewModel() {

    private val actorName: String =
        actorNameFromNavArg(
            (savedStateHandle[Screen.Actor.ARG_NAME] as? String) ?: "",
        )

    private val _uiState = MutableStateFlow(ActorUiState(rawName = actorName))
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.kidsModeActive.collect { active ->
                _uiState.update { it.copy(kidsMode = active) }
            }
        }
        viewModelScope.launch {
            followedPeople.isFollowed(actorName).collect { f ->
                _uiState.update { it.copy(followed = f) }
            }
        }
        load()
    }

    /** Heart tap: local follow toggle, state follows the store. */
    fun toggleFollow() {
        viewModelScope.launch { followedPeople.toggle(actorName) }
    }

    /** Re-runs the whole load (the works error state's Retry button). */
    fun retry() {
        load()
    }

    private fun load() {
        if (actorName.isBlank()) {
            _uiState.update {
                it.copy(
                    personState = PersonState.NotFound,
                    worksLoading = false,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                personState = PersonState.Loading,
                worksLoading = true,
                worksError = false,
            )
        }
        viewModelScope.launch {
            val person = try {
                catalogRepository.getPerson(actorName)
            } catch (ex: CancellationException) {
                // A cancelled load is not a failed load: rethrow so the
                // coroutine ends cancelled instead of painting an error
                // over a screen the viewer already left.
                throw ex
            } catch (_: Exception) {
                // 503 / outage / network: the header still renders, with
                // the "details unavailable" line — the works load below
                // decides the page, not this failure.
                _uiState.update { it.copy(personState = PersonState.Unavailable) }
                null
            }
            if (person != null) {
                _uiState.update {
                    it.copy(
                        person = person,
                        canonicalName = person.name,
                        personState = PersonState.Found,
                    )
                }
            } else if (_uiState.value.personState == PersonState.Loading) {
                // Null with no exception is the repository's 404: no such
                // person. (The Unavailable branch above already set its
                // own state, so this only fires on the true 404.)
                _uiState.update { it.copy(personState = PersonState.NotFound) }
            }
            // Works by the canonical name when the lookup found one, else
            // the raw scraped name — the honest fallback, noisy or not.
            // 3849 "No titles": canonical TMDb spelling may match nothing
            // in catalog cast text while the raw scraped name does (and
            // vice versa). Try canonical, then raw (v1 q= matches cast).
            // 3902: the person endpoint's catalog works win when it
            // sends them (exact credits, roles, current title); the
            // name search is only the fallback for a bio-only server.
            val catalog = person?.catalogWorks.orEmpty()
            if (catalog.isNotEmpty()) {
                val (posts, roles) = personWorksToPosts(
                    catalog,
                    actorLabel = appContext.getString(R.string.actor_role_actor),
                    directorLabel = appContext.getString(R.string.actor_role_director),
                )
                _uiState.update {
                    it.copy(works = posts, workRoles = roles, worksLoading = false)
                }
                return@launch
            }
            val queries = listOfNotNull(person?.name?.takeIf { it.isNotBlank() }, actorName)
                .distinct()
            try {
                var works: List<Post> = emptyList()
                for (q in queries) {
                    works = catalogRepository.getPosts(query = q, page = 1, limit = 100).results
                    if (works.isNotEmpty()) break
                }
                _uiState.update {
                    it.copy(works = works, worksLoading = false)
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                _uiState.update { it.copy(worksLoading = false, worksError = true) }
            }
        }
    }
}
