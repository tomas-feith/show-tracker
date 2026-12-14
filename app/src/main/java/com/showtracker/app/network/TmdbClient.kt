package com.showtracker.app.network

import com.showtracker.app.domain.EpisodeRef
import com.showtracker.app.domain.Keyword
import com.showtracker.app.domain.MovieDetail
import com.showtracker.app.domain.MovieQuery
import com.showtracker.app.domain.MovieResult
import com.showtracker.app.domain.SearchResult
import com.showtracker.app.domain.Season
import com.showtracker.app.domain.ShowDetail
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val BASE = "https://api.themoviedb.org/3"
private const val IMAGE_BASE = "https://image.tmdb.org/t/p"

private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_RATE_LIMITED = 429

/** Raised for any non-OK TMDB response. [message] is written to be shown to the user. */
sealed class TmdbException(
    message: String,
) : Exception(message) {
    class Unauthorized : TmdbException("TMDB rejected your API key.")

    class RateLimited : TmdbException("Rate limited by TMDB. Try again shortly.")

    class Offline : TmdbException("Could not reach TMDB. Check your connection.")

    class Http(
        val status: Int,
    ) : TmdbException("TMDB request failed ($status).")

    /** A 200 whose body was not the shape we expected. */
    class Malformed : TmdbException("TMDB returned something unreadable.")
}

/** Poster URL at a sensible width, or null when the show has no artwork. */
fun posterUrl(
    path: String?,
    size: String = "w342",
): String? = path?.let { "$IMAGE_BASE/$size$it" }

/**
 * TMDB accepts either a v3 API key (a 32-character hex string, passed as a query
 * parameter) or a v4 read access token (a JWT, passed as a bearer header). Users copy
 * whichever one their dashboard shows them, so both are accepted.
 */
private fun isV4Token(key: String): Boolean = key.startsWith("eyJ")

/**
 * TMDB returns `""` rather than null for missing dates in some fields. Normalising to null
 * here keeps the stored and exported value identical to what the React Native build wrote,
 * and the domain already treats null as "not scheduled".
 */
private fun cleanDate(value: String?): String? = value?.takeIf { it.isNotEmpty() }

class TmdbClient(
    private val http: OkHttpClient = defaultClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    /** Overridden only by tests, which point it at a local server. */
    private val baseUrl: String = BASE,
    /**
     * Where the blocking call runs.
     *
     * Injectable so a test can put it on the same scheduler as the code under test. A
     * ViewModel test drives a virtual clock, and work handed to the real IO pool does not
     * belong to that clock - `advanceUntilIdle` returns while the request is still in
     * flight, and the assertions then run against a half-finished load.
     */
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    companion object {
        /** How many shows a library refresh fetches at once. */
        const val DEFAULT_CONCURRENCY = 5

        /**
         * The fewest votes a film needs to be suggested. Below it a score means little and
         * the title is usually something nobody could find to watch anyway.
         */
        const val MIN_MOVIE_VOTES = 100

        /** The `/trending` time window. TMDB also accepts "day"; see [trendingShows]. */
        const val TRENDING_WEEK = "week"

        private const val CONNECT_TIMEOUT_SECONDS = 10L

        /**
         * Longer than the connect timeout: a background refresh on mobile data is worth
         * waiting on, whereas a host that will not connect at all is not.
         */
        private const val READ_TIMEOUT_SECONDS = 20L

        fun defaultClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
    }

    private suspend inline fun <reified T> request(
        key: String,
        path: String,
        params: Map<String, String> = emptyMap(),
    ): T {
        val url =
            (baseUrl + path)
                .toHttpUrl()
                .newBuilder()
                .apply {
                    params.forEach { (k, v) -> addQueryParameter(k, v) }
                    if (!isV4Token(key)) addQueryParameter("api_key", key)
                }.build()

        val body = get(url, key)
        return runCatching { json.decodeFromString<T>(body) }
            .getOrElse { throw TmdbException.Malformed() }
    }

    private suspend fun get(
        url: HttpUrl,
        key: String,
    ): String =
        withContext(io) {
            val request =
                Request
                    .Builder()
                    .url(url)
                    .header("accept", "application/json")
                    .apply { if (isV4Token(key)) header("Authorization", "Bearer $key") }
                    .build()

            val response =
                try {
                    http.newCall(request).execute()
                } catch (e: IOException) {
                    // Connectivity, DNS and timeouts all land here, and none of them is
                    // distinguishable to a user standing on a train.
                    throw TmdbException.Offline().initCause(e)
                }

            response.use {
                when {
                    it.isSuccessful -> it.body?.string() ?: throw TmdbException.Malformed()
                    it.code == HTTP_UNAUTHORIZED -> throw TmdbException.Unauthorized()
                    it.code == HTTP_RATE_LIMITED -> throw TmdbException.RateLimited()
                    else -> throw TmdbException.Http(it.code)
                }
            }
        }

    /** Search TV shows by name, most relevant first. */
    suspend fun searchShows(
        key: String,
        query: String,
    ): List<SearchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val data =
            request<SearchResponse>(
                key,
                "/search/tv",
                mapOf("query" to trimmed, "include_adult" to "false"),
            )

        return data.results.dropAdult()
    }

    /**
     * TMDB's own recommendations for one show.
     *
     * The first page only. It is ordered by TMDB's confidence, so page two is the tail of a
     * list whose head we are already about to re-rank against every other show in the
     * library - and each extra page is another request per library show.
     */
    suspend fun recommendationsFor(
        key: String,
        id: Int,
    ): List<SearchResult> =
        request<SearchResponse>(key, "/tv/$id/recommendations").results.dropAdult()

    /**
     * What is trending on TMDB right now, across everyone - no library involved.
     *
     * [window] is `day` or `week`; week is steadier, a day's list swings on a single
     * premiere.
     */
    suspend fun trendingShows(
        key: String,
        window: String = TRENDING_WEEK,
    ): List<SearchResult> = request<SearchResponse>(key, "/trending/tv/$window").results.dropAdult()

    /** Fetch full detail for one show, including its season list. */
    suspend fun fetchShow(
        key: String,
        id: Int,
    ): ShowDetail = request<DetailResponse>(key, "/tv/$id").toDomain()

    /** Cheap call used to validate a key the user just pasted. */
    suspend fun verifyKey(key: String) {
        request<ConfigurationResponse>(key, "/configuration")
    }

    /**
     * Fetch many shows with bounded concurrency.
     *
     * TMDB tolerates far more, but a phone on mobile data does not, and refreshing a large
     * library should not open eighty sockets at once. Each result is captured separately so
     * one failure cannot abandon the rest: the caller keeps the previous data for whatever
     * did not come back.
     */
    suspend fun fetchShows(
        key: String,
        ids: List<Int>,
        concurrency: Int = DEFAULT_CONCURRENCY,
    ): Map<Int, Result<ShowDetail>> = fanOut(ids, concurrency) { fetchShow(key, it) }

    /**
     * Recommendations for many shows at once, on the same terms as [fetchShows]: bounded
     * concurrency, and one failure captured rather than thrown, because a suggestion list
     * built from nine of ten libraries shows is still worth showing.
     */
    suspend fun fetchRecommendations(
        key: String,
        ids: List<Int>,
        concurrency: Int = DEFAULT_CONCURRENCY,
    ): Map<Int, Result<List<SearchResult>>> =
        fanOut(ids, concurrency) { recommendationsFor(key, it) }

    /**
     * TMDB's keywords for one show.
     *
     * The bridge from television to film: keyword ids are shared across the two, which
     * genres only partly are and recommendations are not at all. See `MovieRecommend.kt`.
     */
    suspend fun keywordsFor(
        key: String,
        showId: Int,
    ): List<Keyword> =
        request<KeywordsResponse>(key, "/tv/$showId/keywords")
            .results
            .filter { it.name.isNotBlank() }
            .map { Keyword(it.id, it.name) }

    /** Keywords for many shows, on the same terms as [fetchShows]. */
    suspend fun fetchKeywords(
        key: String,
        ids: List<Int>,
        concurrency: Int = DEFAULT_CONCURRENCY,
    ): Map<Int, Result<List<Keyword>>> = fanOut(ids, concurrency) { keywordsFor(key, it) }

    /**
     * The first page of films carrying one keyword, most-voted first.
     *
     * Most-voted rather than TMDB's default popularity, because popularity is this week's
     * traffic and would turn every keyword into a list of current releases; vote count is
     * closer to "films people have actually seen and can find". "Recent" asks a second,
     * dated, query rather than re-sorting - see `movieQueries`.
     */
    suspend fun discoverMovies(
        key: String,
        query: MovieQuery,
    ): List<MovieResult> {
        val params =
            buildMap {
                put("with_keywords", query.keywordId.toString())
                put("sort_by", "vote_count.desc")
                put("vote_count.gte", MIN_MOVIE_VOTES.toString())
                put("include_adult", "false")
                put("include_video", "false")
                put("page", "1")
                query.genreId?.let { put("with_genres", it.toString()) }
                query.releasedAfter?.let { put("primary_release_date.gte", it) }
            }
        return request<MovieSearchResponse>(key, "/discover/movie", params)
            .results
            .filterNot { it.adult }
            .map { it.toDomain() }
    }

    /** Many discover queries, on the same terms as [fetchShows]. */
    suspend fun fetchDiscoverMovies(
        key: String,
        queries: List<MovieQuery>,
        concurrency: Int = DEFAULT_CONCURRENCY,
    ): Map<MovieQuery, Result<List<MovieResult>>> =
        fanOut(queries, concurrency) { discoverMovies(key, it) }

    /** A film's keywords, stored with a rating so the ranking can learn from it offline. */
    suspend fun movieKeywords(
        key: String,
        id: Int,
    ): List<Keyword> =
        request<MovieKeywordsResponse>(key, "/movie/$id/keywords")
            .keywords
            .filter { it.name.isNotBlank() }
            .map { Keyword(it.id, it.name) }

    /**
     * TMDB's film-to-film recommendations, first page: the seed list for a liked film. The
     * one recommender this tab can use directly, since a film is what it takes.
     */
    suspend fun movieRecommendations(
        key: String,
        id: Int,
    ): List<MovieResult> =
        request<MovieSearchResponse>(key, "/movie/$id/recommendations")
            .results
            .filterNot { it.adult }
            .map { it.toDomain() }

    /** Recommendations for many liked films, on the same terms as [fetchShows]. */
    suspend fun fetchMovieRecommendations(
        key: String,
        ids: List<Int>,
        concurrency: Int = DEFAULT_CONCURRENCY,
    ): Map<Int, Result<List<MovieResult>>> =
        fanOut(ids, concurrency) { movieRecommendations(key, it) }

    /** Full detail for one film, for the preview sheet. */
    suspend fun fetchMovie(
        key: String,
        id: Int,
    ): MovieDetail = request<MovieDetailResponse>(key, "/movie/$id").toDomain()

    /** The shared bounded fan-out. See [fetchShows] for why it is shaped this way. */
    private suspend fun <K, T> fanOut(
        ids: List<K>,
        concurrency: Int,
        fetch: suspend (K) -> T,
    ): Map<K, Result<T>> =
        coroutineScope {
            val gate = Semaphore(concurrency.coerceAtLeast(1))
            ids
                .distinct()
                .map { id ->
                    async {
                        id to gate.withPermit { runCatching { fetch(id) } }
                    }
                }.awaitAll()
                .toMap()
        }
}

// --- wire types ---

@Serializable
private data class SearchResponse(
    val results: List<SearchItem> = emptyList(),
)

/**
 * Drop adult titles, then map to the domain.
 *
 * `/search/tv` is told `include_adult=false` in the request, but `/trending` and
 * `/tv/{id}/recommendations` accept no such parameter, so for those the same policy can
 * only be applied to the response. Doing it for all three keeps one rule rather than two.
 */
private fun List<SearchItem>.dropAdult(): List<SearchResult> =
    filterNot { it.adult }.map { it.toDomain() }

@Serializable
private data class SearchItem(
    val id: Int,
    val name: String = "",
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    /** Absent on some TV payloads, in which case the title is not adult. */
    val adult: Boolean = false,
) {
    fun toDomain(): SearchResult =
        SearchResult(
            id = id,
            name = name,
            overview = overview,
            posterPath = posterPath,
            firstAirDate = cleanDate(firstAirDate),
            voteAverage = voteAverage,
            voteCount = voteCount,
        )
}

@Serializable
private data class KeywordsResponse(
    /** `/tv/{id}/keywords` calls the list `results`; the movie endpoint says `keywords`. */
    val results: List<RawKeyword> = emptyList(),
)

@Serializable
private data class RawKeyword(
    val id: Int,
    val name: String = "",
)

@Serializable
private data class MovieKeywordsResponse(
    /** The film endpoint's name for it; see [KeywordsResponse]. */
    val keywords: List<RawKeyword> = emptyList(),
)

@Serializable
private data class MovieSearchResponse(
    val results: List<MovieItem> = emptyList(),
)

@Serializable
private data class MovieItem(
    val id: Int,
    val title: String = "",
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    val adult: Boolean = false,
) {
    fun toDomain(): MovieResult =
        MovieResult(
            id = id,
            title = title,
            overview = overview,
            posterPath = posterPath,
            releaseDate = cleanDate(releaseDate),
            voteAverage = voteAverage,
            voteCount = voteCount,
            genreIds = genreIds,
        )
}

@Serializable
private data class MovieDetailResponse(
    val id: Int,
    val title: String = "",
    val overview: String = "",
    val tagline: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    val runtime: Int? = null,
    val genres: List<RawGenre> = emptyList(),
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
) {
    fun toDomain(): MovieDetail =
        MovieDetail(
            id = id,
            title = title,
            overview = overview,
            tagline = tagline,
            posterPath = posterPath,
            releaseDate = cleanDate(releaseDate),
            // TMDB writes 0 for unknown; see MovieDetail.runtime.
            runtime = runtime?.takeIf { it > 0 },
            genres = genres.mapNotNull { it.name.takeIf(String::isNotBlank) },
            voteAverage = voteAverage,
            voteCount = voteCount,
        )
}

@Serializable
private data class ConfigurationResponse(
    val images: JsonImages? = null,
) {
    @Serializable
    data class JsonImages(
        @SerialName("secure_base_url") val secureBaseUrl: String? = null,
    )
}

@Serializable
private data class DetailResponse(
    val id: Int,
    val name: String = "",
    val overview: String = "",
    val status: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val seasons: List<RawSeason> = emptyList(),
    @SerialName("last_episode_to_air") val lastEpisode: RawEpisode? = null,
    @SerialName("next_episode_to_air") val nextEpisode: RawEpisode? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val genres: List<RawGenre> = emptyList(),
    /**
     * TMDB's legacy per-show runtime list. Usually one entry, occasionally several for a
     * show that changed format, and empty for a great many recent ones - see
     * [episodeRunTimeMinutes].
     */
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    val type: String = "",
    @SerialName("number_of_episodes") val numberOfEpisodes: Int = 0,
) {
    /**
     * A typical episode length, or null when the payload supports no honest answer.
     *
     * `episode_run_time` first, averaged because a show that changed format lists each
     * length it has had and neither one alone is representative. When TMDB has left it
     * empty - which it increasingly does - the runtime on the last aired episode is the
     * only other figure in this response, and one real episode beats nothing. Zeroes are
     * dropped rather than averaged in: TMDB uses 0 for unknown, and including it would
     * quietly halve the answer.
     */
    private fun episodeRunTimeMinutes(): Int? {
        val declared = episodeRunTime.filter { it > 0 }
        if (declared.isNotEmpty()) return declared.average().roundToInt()
        return lastEpisode?.runtime?.takeIf { it > 0 }
    }

    fun toDomain(): ShowDetail =
        ShowDetail(
            id = id,
            name = name,
            overview = overview,
            posterPath = posterPath,
            firstAirDate = cleanDate(firstAirDate),
            status = status,
            seasons = seasons.map { it.toDomain() },
            lastEpisode = lastEpisode?.toDomain(),
            nextEpisode = nextEpisode?.toDomain(),
            voteAverage = voteAverage,
            voteCount = voteCount,
            // Blank names dropped: a genre that cannot be named is not a tag anyone can
            // read, and it would render as an empty chip.
            genres = genres.mapNotNull { it.name.takeIf(String::isNotBlank) },
            episodeRunTime = episodeRunTimeMinutes(),
            type = type,
            numberOfEpisodes = numberOfEpisodes,
        )
}

@Serializable
private data class RawGenre(
    val name: String = "",
)

@Serializable
private data class RawSeason(
    @SerialName("season_number") val seasonNumber: Int,
    val name: String = "",
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("episode_count") val episodeCount: Int = 0,
) {
    fun toDomain(): Season = Season(seasonNumber, name, cleanDate(airDate), episodeCount)
}

@Serializable
private data class RawEpisode(
    @SerialName("season_number") val seasonNumber: Int,
    @SerialName("episode_number") val episodeNumber: Int,
    val name: String = "",
    @SerialName("air_date") val airDate: String? = null,
    /**
     * Read only as the fallback in [DetailResponse.episodeRunTimeMinutes], and deliberately
     * not carried into [EpisodeRef]: one episode's length is not a property of the marker,
     * and putting it there would add a column to the stored show for both markers.
     */
    val runtime: Int? = null,
) {
    fun toDomain(): EpisodeRef = EpisodeRef(seasonNumber, episodeNumber, name, cleanDate(airDate))
}
