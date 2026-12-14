package com.showtracker.app.ui

import com.showtracker.app.data.ApiKeySource
import com.showtracker.app.data.MovieLibrary
import com.showtracker.app.data.MovieOptionsStore
import com.showtracker.app.domain.MovieOptions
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

    /** Paths that answer 503. */
    private var failing: (String) -> Boolean = { false }

    private class FakeLibrary(
        private val shows: List<TrackedShow>,
        private val alreadyDismissed: Set<Int> = emptySet(),
    ) : MovieLibrary {
        val dismissals = mutableListOf<Pair<Int, String>>()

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

                    Regex("""/tv/(\d+)/keywords""").find(path)?.let { match ->
                        val ids = keywords[match.groupValues[1].toInt()].orEmpty()
                        val body = ids.joinToString(",") { """{"id":$it,"name":"kw $it"}""" }
                        return MockResponse().setBody("""{"results":[$body]}""")
                    }
                    if (path.endsWith("/discover/movie")) {
                        val keyword = url.queryParameter("with_keywords")!!.toInt()
                        val body =
                            films[keyword].orEmpty().joinToString(",") {
                                """{"id":$it,"title":"Film $it","vote_average":7.0,""" +
                                    """"vote_count":500,"release_date":"2015-01-01"}"""
                            }
                        return MockResponse().setBody("""{"results":[$body]}""")
                    }
                    return MockResponse().setResponseCode(404)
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
}
