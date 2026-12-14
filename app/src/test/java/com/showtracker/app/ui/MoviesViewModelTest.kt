package com.showtracker.app.ui

import com.showtracker.app.data.ApiKeySource
import com.showtracker.app.data.MovieLibrary
import com.showtracker.app.data.MovieOptionsStore
import com.showtracker.app.domain.Keyword
import com.showtracker.app.domain.MovieOptions
import com.showtracker.app.domain.MovieRating
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.network.TmdbClient
import com.showtracker.app.ui.discover.MoviesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The movie tab's ViewModel over a real [TmdbClient] and a local server routed by path:
 * `/tv/{id}/keywords` answers from [keywords], `/discover/movie` from [films] by keyword.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoviesViewModelTest {
    private lateinit var server: MockWebServer
    private lateinit var tmdb: TmdbClient
    private val dispatcher = StandardTestDispatcher()
    private val requests = CopyOnWriteArrayList<String>()

    /** Show id to its keyword ids. */
    private var keywords: Map<Int, List<Int>> = emptyMap()

    /** Keyword id to the film ids discover returns for it. */
    private var films: Map<Int, List<Int>> = emptyMap()

    /** Film id to its keyword ids, for `/movie/{id}/keywords`. */
    private var movieKeywords: Map<Int, List<Int>> = emptyMap()

    /** Film id to the film ids `/movie/{id}/recommendations` returns. */
    private var movieRecs: Map<Int, List<Int>> = emptyMap()

    /** Paths that answer 503. */
    private var failing: (String) -> Boolean = { false }

    private class FakeLibrary(
        private val shows: List<TrackedShow>,
        private val alreadyDismissed: Set<Int> = emptySet(),
        initialRatings: List<MovieRating> = emptyList(),
    ) : MovieLibrary {
        val dismissals = mutableListOf<Pair<Int, String>>()
        val ratings = LinkedHashMap(initialRatings.associateBy { it.id })

        /** Re-emits on every write, as Room does. */
        private val table = MutableStateFlow(ratings.values.toList())

        private fun changed() {
            table.value = ratings.values.toList()
        }

        override suspend fun movieRatings() = ratings.values.toList()

        override fun observeMovieRatings(): Flow<List<MovieRating>> = table

        override suspend fun rateMovie(rating: MovieRating) {
            ratings[rating.id] = rating
            changed()
        }

        override suspend fun setMovieRatingKeywords(
            id: Int,
            keywords: List<Keyword>,
        ) {
            ratings[id]?.let { ratings[id] = it.copy(keywords = keywords) }
            changed()
        }

        override suspend fun forgetMovieRating(id: Int) {
            ratings.remove(id)
            changed()
        }

        override suspend fun all() = shows

        override suspend fun dismissedMovieIds() = alreadyDismissed

        override suspend fun dismissMovie(
            id: Int,
            title: String,
            at: String,
        ) {
            dismissals += id to title
        }
    }

    private class FakeOptions(
        initial: MovieOptions = MovieOptions(),
    ) : MovieOptionsStore {
        val stored = MutableStateFlow(initial)
        override val movieOptions: Flow<MovieOptions> = stored

        override suspend fun setMovieOptions(options: MovieOptions) {
            stored.value = options
        }
    }

    private fun show(
        id: Int,
        favourite: Boolean = false,
    ) = TrackedShow(id = id, name = "Show $id", addedAt = "2026-01-0$id", favourite = favourite)

    private fun viewModel(
        library: MovieLibrary,
        options: MovieOptionsStore = FakeOptions(),
    ) = MoviesViewModel(
        tmdb,
        object : ApiKeySource {
            override val apiKey: Flow<String?> = flowOf("0123456789abcdef0123456789abcdef")
        },
        library,
        options,
        today = { LocalDate.of(2026, 12, 14) },
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val url = request.requestUrl!!
                    val path = url.encodedPath
                    requests += path + "?" + url.query.orEmpty()
                    if (failing(path)) return MockResponse().setResponseCode(503)
                    return route(path, url.queryParameter("with_keywords"))
                        ?: MockResponse().setResponseCode(404)
                }
            }
        server.start()
        tmdb = TmdbClient(baseUrl = server.url("/3").toString().trimEnd('/'), io = dispatcher)
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun `ranks films from the library's shared keywords`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100, 200), 2 to listOf(100))
            films = mapOf(100 to listOf(10, 11), 200 to listOf(11, 12))

            val model = viewModel(FakeLibrary(listOf(show(1), show(2))))
            model.load()
            advanceUntilIdle()

            val tab = model.state.value.data
            assertTrue(tab.loaded)
            assertNull(tab.error)
            // 11 is reached through both keywords, 10 through the shared one, 12 the other.
            assertEquals(listOf(11, 10, 12), tab.items.map { it.movie.id })
        }

    @Test
    fun `starred only with nothing starred asks TMDB nothing`() =
        runTest(dispatcher) {
            val model =
                viewModel(
                    FakeLibrary(listOf(show(1))),
                    FakeOptions(MovieOptions(favouritesOnly = true)),
                )
            model.load()
            advanceUntilIdle()

            assertTrue(model.state.value.data.loaded)
            assertTrue(
                model.state.value.data.items
                    .isEmpty(),
            )
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `stored options are read before the first load`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100), 2 to listOf(200))
            films = mapOf(100 to listOf(10), 200 to listOf(20))

            val model =
                viewModel(
                    FakeLibrary(listOf(show(1, favourite = true), show(2))),
                    FakeOptions(MovieOptions(favouritesOnly = true)),
                )
            model.load()
            advanceUntilIdle()

            assertTrue(model.state.value.options.favouritesOnly)
            assertEquals(
                listOf(10),
                model.state.value.data.items
                    .map { it.movie.id },
            )
        }

    @Test
    fun `changing an option persists it and refetches only what changed`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))
            val store = FakeOptions()

            val model = viewModel(FakeLibrary(listOf(show(1))), store)
            model.load()
            advanceUntilIdle()
            requests.clear()

            model.setOptions(MovieOptions(preferRecent = true))
            advanceUntilIdle()

            assertTrue(store.stored.value.preferRecent)
            // Keywords are cached for the session; the undated query is cached too, so only
            // the new dated query goes out.
            assertEquals(1, requests.size)
            assertTrue(requests.single().contains("primary_release_date.gte=2018-12-14"))
        }

    @Test
    fun `refresh re-asks discover but keeps the keywords`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))

            val model = viewModel(FakeLibrary(listOf(show(1))))
            model.load()
            advanceUntilIdle()
            requests.clear()

            model.refresh()
            advanceUntilIdle()

            assertEquals(listOf("/3/discover/movie"), requests.map { it.substringBefore("?") })
        }

    @Test
    fun `every request failing is an error, not an empty tab`() =
        runTest(dispatcher) {
            failing = { true }

            val model = viewModel(FakeLibrary(listOf(show(1), show(2))))
            model.load()
            advanceUntilIdle()

            val tab = model.state.value.data
            assertNotNull(tab.error)
            assertFalse("a failed tab retries on return", tab.loaded)
            assertFalse(tab.loading)
        }

    @Test
    fun `one show's keywords failing still gives a list, marked incomplete`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))
            failing = { it.contains("/tv/2/") }

            val model = viewModel(FakeLibrary(listOf(show(1), show(2))))
            model.load()
            advanceUntilIdle()

            val tab = model.state.value.data
            assertEquals(listOf(10), tab.items.map { it.movie.id })
            assertNotNull(tab.note)
        }

    @Test
    fun `dismissing a film removes it and records the title`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10, 11, 12))
            val library = FakeLibrary(listOf(show(1)))

            val model = viewModel(library)
            model.load()
            advanceUntilIdle()

            model.dismiss(11)
            advanceUntilIdle()

            assertEquals(
                listOf(10, 12),
                model.state.value.data.items
                    .map { it.movie.id },
            )
            assertEquals(listOf(11 to "Film 11"), library.dismissals)
        }

    @Test
    fun `already dismissed films never enter the list`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10, 11))

            val model = viewModel(FakeLibrary(listOf(show(1)), alreadyDismissed = setOf(10)))
            model.load()
            advanceUntilIdle()

            assertEquals(
                listOf(11),
                model.state.value.data.items
                    .map { it.movie.id },
            )
        }

    @Test
    fun `show more pages through the pool without asking TMDB again`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to (1000 until 1045).toList())

            val model = viewModel(FakeLibrary(listOf(show(1))))
            model.load()
            advanceUntilIdle()
            assertTrue(model.state.value.moreSuggestions)
            val before = server.requestCount

            model.showMore()
            advanceUntilIdle()

            assertEquals(15, model.state.value.data.items.size)
            assertFalse(model.state.value.moreSuggestions)
            assertEquals(before, server.requestCount)
        }

    private fun keywordsJson(ids: List<Int>): String =
        ids.joinToString(",") { """{"id":$it,"name":"kw $it"}""" }

    /** The fake TMDB: answers by path, from the maps above. */
    private fun route(
        path: String,
        withKeywords: String?,
    ): MockResponse? {
        val show = Regex("""/tv/(\d+)/keywords""").find(path)
        val movie = Regex("""/movie/(\d+)/(keywords|recommendations)""").find(path)
        val body =
            when {
                show != null -> {
                    """{"results":[${keywordsJson(
                        keywords[show.groupValues[1].toInt()].orEmpty(),
                    )}]}"""
                }

                movie != null && movie.groupValues[2] == "keywords" -> {
                    val ids = movieKeywords[movie.groupValues[1].toInt()].orEmpty()
                    """{"keywords":[${keywordsJson(ids)}]}"""
                }

                movie != null -> {
                    filmsJson(movieRecs[movie.groupValues[1].toInt()].orEmpty())
                }

                path.endsWith("/discover/movie") -> {
                    filmsJson(films[withKeywords!!.toInt()].orEmpty())
                }

                else -> {
                    null
                }
            }
        return body?.let { MockResponse().setBody(it) }
    }

    private fun filmsJson(ids: List<Int>): String =
        ids.joinToString(prefix = """{"results":[""", postfix = "]}", separator = ",") {
            """{"id":$it,"title":"Film $it","vote_average":7.0,"vote_count":500,""" +
                """"release_date":"2015-01-01"}"""
        }

    @Test
    fun `a like keeps the film, marks it, and saves it with its keywords`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10, 11))
            movieKeywords = mapOf(10 to listOf(500, 501))
            val library = FakeLibrary(listOf(show(1)))

            val model = viewModel(library)
            model.load()
            advanceUntilIdle()
            val film =
                model.state.value.data.items
                    .first { it.movie.id == 10 }
                    .movie

            model.like(film)
            advanceUntilIdle()

            assertEquals(
                listOf(10, 11),
                model.state.value.data.items
                    .map { it.movie.id },
            )
            assertEquals(true, model.state.value.ratings[10])
            val saved = library.ratings.getValue(10)
            assertTrue(saved.liked)
            assertEquals(listOf(500, 501), saved.keywords?.map { it.id })
        }

    @Test
    fun `liking twice takes the like back`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))
            val library = FakeLibrary(listOf(show(1)))

            val model = viewModel(library)
            model.load()
            advanceUntilIdle()
            val film =
                model.state.value.data.items
                    .single()
                    .movie

            model.like(film)
            model.like(film)
            advanceUntilIdle()

            assertNull(model.state.value.ratings[10])
            assertTrue("the undo must win over the like it undoes", library.ratings.isEmpty())
        }

    @Test
    fun `a dislike hides the film now and keeps it out after a refresh`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10, 11))
            val library = FakeLibrary(listOf(show(1)))

            val model = viewModel(library)
            model.load()
            advanceUntilIdle()

            model.dislike(
                model.state.value.data.items
                    .first { it.movie.id == 10 }
                    .movie,
            )
            advanceUntilIdle()
            assertEquals(
                listOf(11),
                model.state.value.data.items
                    .map { it.movie.id },
            )
            assertEquals(false, library.ratings.getValue(10).liked)

            model.refresh()
            advanceUntilIdle()
            assertEquals(
                listOf(11),
                model.state.value.data.items
                    .map { it.movie.id },
            )
        }

    @Test
    fun `a liked film's recommendations join the list`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))
            movieRecs = mapOf(77 to listOf(20))
            val liked = MovieRating(77, "Interstellar", liked = true, keywords = emptyList())

            val model = viewModel(FakeLibrary(listOf(show(1)), initialRatings = listOf(liked)))
            model.load()
            advanceUntilIdle()

            val items = model.state.value.data.items
            assertEquals(setOf(10, 20), items.map { it.movie.id }.toSet())
            assertEquals(listOf("Interstellar"), items.first { it.movie.id == 20 }.becauseOf)
            assertEquals(true, model.state.value.ratings[77])
        }

    @Test
    fun `a rating saved without keywords has them filled in on the next load`() =
        runTest(dispatcher) {
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))
            movieKeywords = mapOf(77 to listOf(500))
            val offline = MovieRating(77, "Interstellar", liked = false, keywords = null)
            val library = FakeLibrary(listOf(show(1)), initialRatings = listOf(offline))

            val model = viewModel(library)
            model.load()
            advanceUntilIdle()

            assertEquals(
                listOf(500),
                library.ratings
                    .getValue(77)
                    .keywords
                    ?.map { it.id },
            )
        }

    @Test
    fun `a rating forgotten elsewhere clears its mark here`() =
        runTest(dispatcher) {
            // The ViewModel outlives a trip to Settings. With a copy taken at load, the
            // forgotten like still showed filled and re-liking took two taps.
            keywords = mapOf(1 to listOf(100))
            films = mapOf(100 to listOf(10))
            val library = FakeLibrary(listOf(show(1)))

            val model = viewModel(library)
            model.load()
            advanceUntilIdle()
            val film =
                model.state.value.data.items
                    .single()
                    .movie
            model.like(film)
            advanceUntilIdle()
            assertEquals(true, model.state.value.ratings[10])

            library.forgetMovieRating(10) // what Settings does
            advanceUntilIdle()
            assertNull(model.state.value.ratings[10])

            model.like(film) // one tap likes it again
            advanceUntilIdle()
            assertEquals(true, model.state.value.ratings[10])
            assertTrue(library.ratings.getValue(10).liked)
        }

    @Test
    fun `stored ratings show before the first load finishes`() =
        runTest(dispatcher) {
            val liked = MovieRating(77, "Interstellar", liked = true, keywords = emptyList())
            val model = viewModel(FakeLibrary(emptyList(), initialRatings = listOf(liked)))
            advanceUntilIdle()

            assertEquals(mapOf(77 to true), model.state.value.ratings)
        }
}
