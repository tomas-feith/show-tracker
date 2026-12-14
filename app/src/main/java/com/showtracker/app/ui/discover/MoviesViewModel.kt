package com.showtracker.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.showtracker.app.AppContainer
import com.showtracker.app.data.ApiKeySource
import com.showtracker.app.data.MovieLibrary
import com.showtracker.app.data.MovieOptionsStore
import com.showtracker.app.domain.Keyword
import com.showtracker.app.domain.KeywordHits
import com.showtracker.app.domain.MovieCandidate
import com.showtracker.app.domain.MovieDetail
import com.showtracker.app.domain.MovieOptions
import com.showtracker.app.domain.MovieQuery
import com.showtracker.app.domain.MovieResult
import com.showtracker.app.domain.SUGGESTIONS_PER_PAGE
import com.showtracker.app.domain.SUGGESTION_POOL
import com.showtracker.app.domain.ShowTaste
import com.showtracker.app.domain.buildTasteProfile
import com.showtracker.app.domain.movieQueries
import com.showtracker.app.domain.rankMovies
import com.showtracker.app.network.TmdbClient
import com.showtracker.app.ui.catchingUserFacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

data class MoviesUiState(
    val data: TabData<MovieCandidate> = TabData(),
    val options: MovieOptions = MovieOptions(),
    /** Whether "show more" has a further page to show. */
    val moreSuggestions: Boolean = false,
)

/** The film being looked at. Header fields come from the row; [detail] follows. */
data class MoviePreview(
    val movie: MovieResult,
    /** Why it was suggested, carried from the row so the sheet can say it too. */
    val reason: String = "",
    val loading: Boolean = true,
    val detail: MovieDetail? = null,
    val error: String? = null,
)

/**
 * Backs the movie tab of discovery.
 *
 * Its own ViewModel rather than a fourth branch of [DiscoverViewModel]: every step differs
 * - keywords instead of recommendations, a taste profile instead of seed agreement, films
 * instead of shows, options the other tabs do not have - and the two share nothing but the
 * tab row they are drawn under.
 *
 * Two session caches keep it cheap. Keywords per show never meaningfully change, so they
 * are fetched once per show per session; discover results are cached per [MovieQuery], so
 * flipping a chip asks TMDB only for the requests that chip actually changed. Refresh
 * empties the second and keeps the first.
 */
class MoviesViewModel(
    private val tmdb: TmdbClient,
    private val settings: ApiKeySource,
    private val library: MovieLibrary,
    private val optionsStore: MovieOptionsStore,
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    private val _state = MutableStateFlow(MoviesUiState())
    val state: StateFlow<MoviesUiState> = _state.asStateFlow()

    private val _preview = MutableStateFlow<MoviePreview?>(null)
    val preview: StateFlow<MoviePreview?> = _preview.asStateFlow()

    private var running: Job? = null

    /** As in [DiscoverViewModel]: lets a cancelled load tell it is no longer current. */
    private var generation = 0

    /**
     * Whether [MoviesUiState.options] has been read from the store yet. After the first
     * read the state is the source of truth and the store only its copy, so a chip tapped
     * twice in quick succession cannot be overtaken by its own slower write.
     */
    private var optionsRead = false

    private val keywordCache = HashMap<Int, List<Keyword>>()
    private val discoverCache = HashMap<MovieQuery, List<MovieResult>>()

    private var pool: List<MovieCandidate> = emptyList()
    private var page = 0

    /**
     * Load the tab unless it is already loaded. [force] reloads, and also replaces a load
     * already in flight - an option changed mid-load must not be answered with the result
     * for the old options.
     */
    fun load(force: Boolean = false) {
        val current = _state.value.data
        if (!force && (current.loading || current.loaded)) return

        running?.cancel()
        val mine = ++generation
        running =
            viewModelScope.launch {
                setData { it.copy(loading = true, error = null, note = null) }
                // In a `finally` for the reason given in DiscoverViewModel.load: a cancelled
                // load never reaches onFailure, and only this clears its spinner.
                try {
                    catchingUserFacing {
                        val key = settings.apiKey.first() ?: error("No TMDB key configured.")
                        loadMovies(key)
                    }.onFailure { failure ->
                        setData {
                            it.copy(error = failure.message ?: "Could not load suggestions.")
                        }
                    }
                } finally {
                    if (mine == generation) setData { it.copy(loading = false) }
                }
            }
    }

    /** Re-ask TMDB from scratch, keeping the per-show keywords; back to page 1. */
    fun refresh() {
        discoverCache.clear()
        load(force = true)
    }

    fun setOptions(options: MovieOptions) {
        if (options == _state.value.options && optionsRead) return
        optionsRead = true
        _state.update { it.copy(options = options) }
        viewModelScope.launch { optionsStore.setMovieOptions(options) }
        load(force = true)
    }

    /** The next page of the ranked pool. No network. */
    fun showMore() {
        val start = (page + 1) * SUGGESTIONS_PER_PAGE
        if (start >= pool.size) return
        page += 1
        showPage()
    }

    private suspend fun loadMovies(key: String) {
        if (!optionsRead) {
            optionsRead = true
            val stored = optionsStore.movieOptions.first()
            _state.update { it.copy(options = stored) }
        }
        val options = _state.value.options

        val seeds =
            library
                .all()
                .filter { !options.favouritesOnly || it.favourite }
                // Newest first: the profile's ties go to what was followed most recently.
                .sortedByDescending { it.addedAt }

        if (seeds.isEmpty()) {
            adopt(emptyList(), note = null)
            return
        }

        val keywordFailures = fillKeywords(key, seeds.map { it.id })
        val tastes =
            seeds.mapNotNull { show ->
                keywordCache[show.id]?.let { ShowTaste(show.name, it, show.genres) }
            }
        // Every seed failing is a failed load, not a library with nothing to match.
        if (tastes.isEmpty() && keywordFailures.isNotEmpty()) throw keywordFailures.first()

        val profile = buildTasteProfile(tastes)
        if (profile.keywords.isEmpty()) {
            adopt(emptyList(), note = null)
            return
        }

        val queries = movieQueries(profile, options, today())
        val queryFailures = fillDiscover(key, queries)
        val hits =
            queries.mapNotNull { query ->
                discoverCache[query]?.let { KeywordHits(query.keywordId, it) }
            }
        if (hits.isEmpty() && queryFailures.isNotEmpty()) throw queryFailures.first()

        val ranked =
            rankMovies(
                profile,
                hits,
                options,
                today(),
                exclude = library.dismissedMovieIds(),
                limit = SUGGESTION_POOL,
            )
        adopt(ranked, describePartial(keywordFailures.size + queryFailures.size))
    }

    /**
     * Fetch keywords for every seed not already cached, retrying the failures once.
     * Returns what still failed.
     */
    private suspend fun fillKeywords(
        key: String,
        ids: List<Int>,
    ): List<Throwable> {
        val missing = ids.filterNot { it in keywordCache }
        return retrying(missing, { tmdb.fetchKeywords(key, it) }) { id, keywords ->
            keywordCache[id] = keywords
        }
    }

    /** As [fillKeywords], for the discover queries. */
    private suspend fun fillDiscover(
        key: String,
        queries: List<MovieQuery>,
    ): List<Throwable> {
        val missing = queries.filterNot { it in discoverCache }
        return retrying(missing, { tmdb.fetchDiscoverMovies(key, it) }) { query, results ->
            discoverCache[query] = results
        }
    }

    /**
     * Ask for [ids], then once more for whatever failed - nearly every failure here is a
     * rate limit or a dropped connection, as in [DiscoverViewModel]. Successes go to
     * [store]; the failures that survived the retry are returned.
     */
    private suspend fun <K, T> retrying(
        ids: List<K>,
        fetch: suspend (List<K>) -> Map<K, Result<T>>,
        store: (K, T) -> Unit,
    ): List<Throwable> {
        if (ids.isEmpty()) return emptyList()
        var results = fetch(ids)
        val failed = results.filterValues { it.isFailure }.keys
        if (failed.isNotEmpty()) {
            delay(DiscoverViewModel.RETRY_DELAY_MS)
            results = results + fetch(failed.toList())
        }
        results.forEach { (id, result) -> result.getOrNull()?.let { store(id, it) } }
        return results.values.mapNotNull { it.exceptionOrNull() }
    }

    private fun adopt(
        ranked: List<MovieCandidate>,
        note: String?,
    ) {
        pool = ranked
        page = 0
        showPage()
        setData { it.copy(note = note) }
    }

    private fun showPage() {
        val window = pool.drop(page * SUGGESTIONS_PER_PAGE).take(SUGGESTIONS_PER_PAGE)
        _state.update {
            it.copy(
                data = it.data.copy(items = window, loading = false, loaded = true),
                moreSuggestions = (page + 1) * SUGGESTIONS_PER_PAGE < pool.size,
            )
        }
    }

    // --- preview ---

    fun openPreview(
        movie: MovieResult,
        reason: String,
    ) {
        _preview.value = MoviePreview(movie, reason)
        viewModelScope.launch {
            catchingUserFacing {
                val key = settings.apiKey.first() ?: error("No TMDB key configured.")
                tmdb.fetchMovie(key, movie.id)
            }.onSuccess { detail ->
                updatePreview(movie.id) { it.copy(loading = false, detail = detail) }
            }.onFailure { failure ->
                updatePreview(movie.id) {
                    it.copy(loading = false, error = failure.message ?: "Could not load that film.")
                }
            }
        }
    }

    fun closePreview() {
        _preview.value = null
    }

    /** Apply [block] only while [id] is still the film on screen. */
    private fun updatePreview(
        id: Int,
        block: (MoviePreview) -> MoviePreview,
    ) {
        _preview.update { current -> if (current?.movie?.id != id) current else block(current) }
    }

    // --- dismissals ---

    /**
     * "Not interested" (or "seen it"): hide a film for good.
     *
     * Removed from the pool in place, so the page refills from behind instead of
     * reshuffling under the user's finger.
     */
    fun dismiss(id: Int) {
        val title =
            pool.firstOrNull { it.movie.id == id }?.movie?.title
                ?: _preview.value
                    ?.movie
                    ?.takeIf { it.id == id }
                    ?.title
                ?: ""

        viewModelScope.launch {
            library.dismissMovie(id, title, Instant.now().toString())
            if (pool.any { it.movie.id == id }) {
                pool = pool.filterNot { it.movie.id == id }
                if (page > 0 && page * SUGGESTIONS_PER_PAGE >= pool.size) page -= 1
                showPage()
            }
            if (_preview.value?.movie?.id == id) closePreview()
        }
    }

    fun dismissError() {
        setData { it.copy(error = null) }
    }

    private fun setData(block: (TabData<MovieCandidate>) -> TabData<MovieCandidate>) {
        _state.update { it.copy(data = block(it.data)) }
    }

    companion object {
        private fun describePartial(failures: Int): String? =
            when (failures) {
                0 -> null
                1 -> "Incomplete: one request to TMDB failed."
                else -> "Incomplete: $failures requests to TMDB failed."
            }

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MoviesViewModel(
                        container.tmdb,
                        container.settings,
                        container.movies,
                        container.settings,
                    ) as T
            }
    }
}
