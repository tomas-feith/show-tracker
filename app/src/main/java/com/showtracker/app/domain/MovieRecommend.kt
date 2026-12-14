package com.showtracker.app.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow

// Movie suggestions for a library of television.
//
// TMDB has no endpoint that goes from a show to films: `/tv/{id}/recommendations` returns
// television only, so the agreement-between-seeds ranking in Recommend.kt has nothing to
// count here. What TV and film do share is TMDB's keyword vocabulary - "time travel",
// "heist", "dystopia" carry the same ids on both - so the bridge is a taste profile: the
// keywords the user's shows have in common, weighted by how many shows carry each, asked
// of `/discover/movie` one keyword at a time and folded back into one ranked list.
//
// Movies are suggested, never tracked. Nothing here is stored except the ids the user said
// "not interested" to.

/** One TMDB keyword. Names arrive lowercase, as TMDB writes them. */
data class Keyword(
    val id: Int,
    val name: String,
)

/** A movie as `/discover/movie` returns it: enough for a row, not for the sheet. */
data class MovieResult(
    val id: Int,
    val title: String,
    val overview: String = "",
    val posterPath: String? = null,
    /** ISO date, null when TMDB has none. */
    val releaseDate: String? = null,
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val genreIds: List<Int> = emptyList(),
)

/** `/movie/{id}`, for the preview sheet. */
data class MovieDetail(
    val id: Int,
    val title: String,
    val overview: String = "",
    val tagline: String = "",
    val posterPath: String? = null,
    val releaseDate: String? = null,
    /** Minutes; null rather than 0 when TMDB does not know, so nothing renders "0m". */
    val runtime: Int? = null,
    val genres: List<String> = emptyList(),
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
)

/** A movie the user hid from suggestions, as Settings lists it. */
data class DismissedMovie(
    val id: Int,
    val title: String,
    /** ISO timestamp. */
    val dismissedAt: String,
)

data class MovieGenre(
    val id: Int,
    val name: String,
)

/**
 * TMDB's movie genres.
 *
 * Fixed here rather than fetched from `/genre/movie/list`: the list has not changed in
 * years, the TV-to-film mapping below has to name these ids anyway, and a request just to
 * draw the genre picker would make the picker fail offline for no gain. "TV Movie" is left
 * out - as a genre to ask for it is a production format, not a taste.
 */
val MOVIE_GENRES: List<MovieGenre> =
    listOf(
        MovieGenre(28, "Action"),
        MovieGenre(12, "Adventure"),
        MovieGenre(16, "Animation"),
        MovieGenre(35, "Comedy"),
        MovieGenre(80, "Crime"),
        MovieGenre(99, "Documentary"),
        MovieGenre(18, "Drama"),
        MovieGenre(10751, "Family"),
        MovieGenre(14, "Fantasy"),
        MovieGenre(36, "History"),
        MovieGenre(27, "Horror"),
        MovieGenre(10402, "Music"),
        MovieGenre(9648, "Mystery"),
        MovieGenre(10749, "Romance"),
        MovieGenre(878, "Science Fiction"),
        MovieGenre(53, "Thriller"),
        MovieGenre(10752, "War"),
        MovieGenre(37, "Western"),
    )

/**
 * TV genre names, as stored on [TrackedShow.genres], to the movie genre ids they mean.
 *
 * Only partly the identity. Drama, Comedy, Crime and the like share an id across the two
 * lists, but TV folds pairs together - "Sci-Fi & Fantasy" is two film genres - and has
 * genres film does not ("Reality", "Talk", "News", "Soap"), which map to nothing rather
 * than to a guess. Keyed by name because the name is what the library stores.
 */
private val TV_TO_MOVIE_GENRES: Map<String, List<Int>> =
    mapOf(
        "Action & Adventure" to listOf(28, 12),
        "Animation" to listOf(16),
        "Comedy" to listOf(35),
        "Crime" to listOf(80),
        "Documentary" to listOf(99),
        "Drama" to listOf(18),
        "Family" to listOf(10751),
        "Kids" to listOf(10751),
        "Mystery" to listOf(9648),
        "Sci-Fi & Fantasy" to listOf(878, 14),
        "War & Politics" to listOf(10752),
        "Western" to listOf(37),
    )

fun movieGenresFor(tvGenres: List<String>): Set<Int> =
    tvGenres.flatMap { TV_TO_MOVIE_GENRES[it].orEmpty() }.toSet()

/**
 * Keywords that describe how a title was made rather than what it is about.
 *
 * Without this, "based on novel or book" is the strongest keyword in almost any library -
 * half of all drama is adapted from something - and the top of every list is whatever
 * famous film happens to be adapted, regardless of subject. Matched by name since that is
 * what is legible here; an id list would be a set of unexplained numbers.
 */
private val GENERIC_KEYWORDS =
    setOf(
        "based on novel or book",
        "based on comic",
        "woman director",
        "miniseries",
        "duringcreditsstinger",
        "aftercreditsstinger",
        "sequel",
        "remake",
    )

/** What the movie tab is asked to do, as the chips above it set it. */
data class MovieOptions(
    /** Build the profile from starred shows only. */
    val favouritesOnly: Boolean = false,
    /** Lean towards films from the last few years. A weighting, not a cutoff. */
    val preferRecent: Boolean = false,
    /** Lean harder on the score. A weighting, not a cutoff. */
    val preferHighlyRated: Boolean = false,
    /** Only this movie genre, or any when null. The one hard filter. */
    val genreId: Int? = null,
)

/** One library show's contribution to the profile. */
data class ShowTaste(
    val showName: String,
    val keywords: List<Keyword>,
    /** TV genre names, as the library stores them. */
    val genres: List<String> = emptyList(),
)

/**
 * A keyword in the profile, with what put it there: the shows carrying it and the liked
 * films carrying it - at least one of the two is non-empty - and how many disliked films
 * carry it. See `MovieFeedback.kt`.
 */
data class ProfileKeyword(
    val keyword: Keyword,
    val shows: List<String>,
    val likedFilms: List<String> = emptyList(),
    val dislikes: Int = 0,
) {
    val weight: Double
        get() = (shows.size + LIKED_KEYWORD_WEIGHT * likedFilms.size) * DISLIKE_DAMP.pow(dislikes)
}

data class TasteProfile(
    /** Strongest first. */
    val keywords: List<ProfileKeyword>,
    /** Movie genre id to the share of seed shows (0..1) that map to it. */
    val genreShare: Map<Int, Double>,
    /** Movie genre id to the rated films' lean, -1..1; see [genreLean]. */
    val genreLean: Map<Int, Double> = emptyMap(),
)

/**
 * How many keywords are asked about: one `/discover/movie` request each, two with
 * "recent" on. Past a dozen the weakest are a single show's incidental tags.
 */
const val PROFILE_KEYWORDS = 12

/**
 * The keywords the seeds have in common, most widely shared first, adjusted by the
 * user's film ratings.
 *
 * Ties - nearly everything in a small library is tied at one - keep the order the keywords
 * were first met in, and the seeds arrive newest first, so what was followed most recently
 * wins. A show or film listing the same keyword twice counts once.
 *
 * Two quotas: [limit] keywords that at least one show carries, then up to [likedLimit]
 * that only liked films carry. One list would never admit the second kind - a liked
 * film's lone keyword weighs one, and a large library's twelfth-strongest weighs more -
 * and those are exactly the keywords that let a like widen the list.
 */
fun buildTasteProfile(
    seeds: List<ShowTaste>,
    ratings: List<MovieRating> = emptyList(),
    limit: Int = PROFILE_KEYWORDS,
    likedLimit: Int = LIKED_KEYWORDS,
): TasteProfile {
    val keywords = LinkedHashMap<Int, Keyword>()
    val shows = LinkedHashMap<Int, MutableList<String>>()
    val liked = LinkedHashMap<Int, MutableList<String>>()
    val dislikes = HashMap<Int, Int>()

    fun tally(
        source: List<Keyword>,
        record: (Keyword) -> Unit,
    ) {
        source
            .filterNot { it.name.lowercase() in GENERIC_KEYWORDS }
            .distinctBy { it.id }
            .forEach(record)
    }

    seeds.forEach { seed ->
        tally(seed.keywords) {
            keywords.putIfAbsent(it.id, it)
            shows.getOrPut(it.id) { mutableListOf() }.add(seed.showName)
        }
    }
    ratings.forEach { rating ->
        tally(rating.keywords.orEmpty()) {
            if (rating.liked) {
                keywords.putIfAbsent(it.id, it)
                liked.getOrPut(it.id) { mutableListOf() }.add(rating.title)
            } else {
                dislikes.merge(it.id, 1, Int::plus)
            }
        }
    }

    val all =
        keywords.values.map {
            ProfileKeyword(
                keyword = it,
                shows = shows[it.id].orEmpty(),
                likedFilms = liked[it.id].orEmpty(),
                dislikes = dislikes[it.id] ?: 0,
            )
        }
    // Stable sorts throughout, so first-met order survives as the tiebreak.
    val fromShows =
        all.filter { it.shows.isNotEmpty() }.sortedByDescending { it.weight }.take(
            limit,
        )
    val fromLikes =
        all
            .filter { it.shows.isEmpty() }
            .sortedByDescending { it.weight }
            .take(likedLimit)
    val ranked = (fromShows + fromLikes).sortedByDescending { it.weight }

    val genreCounts = HashMap<Int, Int>()
    seeds.forEach { seed ->
        movieGenresFor(seed.genres).forEach { genreCounts.merge(it, 1, Int::plus) }
    }
    val genreShare =
        if (seeds.isEmpty()) {
            emptyMap()
        } else {
            genreCounts.mapValues { (_, count) -> count.toDouble() / seeds.size }
        }

    return TasteProfile(ranked, genreShare, genreLean(ratings))
}

/**
 * One `/discover/movie` request: the films carrying one keyword.
 *
 * A value rather than loose parameters because it is also the cache key: changing an
 * option re-asks only the requests that option actually changed.
 */
data class MovieQuery(
    val keywordId: Int,
    val genreId: Int? = null,
    /** ISO date; only films released on or after it. Null for no lower bound. */
    val releasedAfter: String? = null,
)

/** How far back "recent" reaches when it asks TMDB for an extra batch of newer films. */
const val RECENT_YEARS = 8L

/**
 * The requests a profile needs under [options].
 *
 * With "recent" on, each keyword is asked twice: once without a date and once for the
 * last [RECENT_YEARS]. Sorting by vote count - which the discover call does, so the
 * results are films people have actually seen - otherwise fills every keyword's single
 * page with decades-old classics, and no amount of reweighting can promote a recent film
 * that was never fetched.
 */
fun movieQueries(
    profile: TasteProfile,
    options: MovieOptions,
    today: LocalDate,
): List<MovieQuery> {
    val cutoff = today.minusYears(RECENT_YEARS).toString()
    return profile.keywords.flatMap { entry ->
        val id = entry.keyword.id
        listOfNotNull(
            MovieQuery(id, options.genreId),
            MovieQuery(id, options.genreId, cutoff).takeIf { options.preferRecent },
        )
    }
}

/** The films one keyword's request returned. */
data class KeywordHits(
    val keywordId: Int,
    val results: List<MovieResult>,
)

/** A ranked suggestion, with what earned it its place. */
data class MovieCandidate(
    val movie: MovieResult,
    /**
     * Matched profile keywords, strongest first. Empty only for a film reached solely
     * through a liked film's recommendations.
     */
    val keywords: List<String>,
    /**
     * The library shows and liked films behind it, most involved first: shows and liked
     * films carrying its keywords, then liked films that TMDB recommended it for.
     */
    val becauseOf: List<String>,
    val score: Double,
)

/**
 * How much a perfect genre match multiplies the keyword score by, less one.
 *
 * Keywords are the main signal and genre the correction: "time travel" matches a
 * family comedy and a bleak thriller alike, and a library of thrillers should see the
 * second first. At 1.0 genre can at most double a score, so two shared keywords still beat
 * one keyword in exactly the right genres.
 */
private const val GENRE_WEIGHT = 1.0

/** The score the rating factor is measured against; above it helps, below it hurts. */
private const val RATING_PIVOT = 6.5

/** How steeply the score counts: gently always, hard with "highly rated" on. */
private const val RATING_EXPONENT = 1.0
private const val RATING_EXPONENT_PREFERRED = 4.0

/** With "recent" on, a film loses half its recency bonus every this many years... */
private const val RECENCY_HALF_LIFE_YEARS = 6.0

/** ...down to this fraction of its score, so a great old film is demoted, not buried. */
private const val RECENCY_FLOOR = 0.3

private const val DAYS_PER_YEAR = 365.25

/**
 * Each further keyword a film matches counts this much of the one before it.
 *
 * TMDB tags one theme with several keywords at once - "superhero", "super power", "marvel
 * cinematic universe (mcu)" - so a straight sum counts a superhero film's one theme three
 * times over and buries every film that shares a different theme with the library. Halving
 * still rewards a second, genuinely different, match.
 */
private const val STACK_DECAY = 0.5

/**
 * What a keyword is worth to the next film, per film already placed above it on its
 * strength.
 *
 * Without this, whichever theme dominates the library fills the whole first page: a
 * library with five superhero shows got nineteen superhero films in a row. With it, the
 * strongest theme still leads, but each film it places costs it half its pull, and the
 * other themes get turns. Diminishing returns rather than a hard cap per keyword, because
 * a cap would cut off a theme the library really is mostly about.
 */
private const val REPEAT_DECAY = 0.5

/**
 * Fold every keyword's results into one ranked list.
 *
 * The base score is built from the weights of the profile keywords a film matched, so a
 * film several of the user's shows lead to outranks one a single show leads to - the same
 * idea as agreement between seeds, applied to keywords. Further keywords count less than
 * the first ([STACK_DECAY]), and the list is picked greedily, each keyword losing pull
 * every time it places a film ([REPEAT_DECAY]), so one theme cannot take the whole page.
 * Genre affinity, rating and (optionally) recency then scale it; see the constants above.
 *
 * [exclude] carries the dismissed ids. With [MovieOptions.genreId] set, anything outside
 * that genre is dropped even if TMDB returned it, so the filter holds for cached results
 * fetched before it was set.
 */
fun rankMovies(
    profile: TasteProfile,
    hits: List<KeywordHits>,
    options: MovieOptions,
    today: LocalDate,
    exclude: Set<Int> = emptySet(),
    limit: Int = SUGGESTION_POOL,
    /** Recommendations for liked films; see `MovieFeedback.kt`. */
    filmHits: List<FilmHits> = emptyList(),
): List<MovieCandidate> {
    val inProfile = profile.keywords.map { it.keyword.id }.toSet()
    val movies = LinkedHashMap<Int, MovieResult>()
    val matched = HashMap<Int, MutableSet<Int>>()
    val fromFilms = HashMap<Int, MutableSet<String>>()

    fun eligible(results: List<MovieResult>) =
        results.filter { movie ->
            movie.id !in exclude && (options.genreId == null || options.genreId in movie.genreIds)
        }

    for (hit in hits.filter { it.keywordId in inProfile }) {
        for (movie in eligible(hit.results)) {
            movies.putIfAbsent(movie.id, movie)
            // A set, so the same keyword's dated and undated batches count once.
            matched.getOrPut(movie.id) { HashSet() }.add(hit.keywordId)
        }
    }
    for (hit in filmHits) {
        for (movie in eligible(hit.results)) {
            movies.putIfAbsent(movie.id, movie)
            fromFilms.getOrPut(movie.id) { LinkedHashSet() }.add(hit.likedTitle)
        }
    }

    val pending =
        movies.values
            .map { movie ->
                val keywordIds = matched[movie.id].orEmpty()
                Scored(
                    movie = movie,
                    entries = profile.keywords.filter { it.keyword.id in keywordIds },
                    likedSources = fromFilms[movie.id].orEmpty().toList(),
                    multiplier =
                        (1 + GENRE_WEIGHT * genreAffinity(movie, profile)) *
                            genreFeedback(movie, profile) *
                            ratingFactor(movie, options) *
                            recencyFactor(movie, options, today),
                )
            }.toMutableList()

    return pickDiverse(pending, limit)
}

/**
 * A film before placement: its matched keywords, the liked films TMDB recommended it for,
 * and everything else as one factor.
 */
private class Scored(
    val movie: MovieResult,
    /** In profile order, strongest first. */
    val entries: List<ProfileKeyword>,
    val likedSources: List<String>,
    val multiplier: Double,
) {
    val rating: Double = weightedRating(movie.voteAverage, movie.voteCount)

    /** Each signal's key in the placement's usage count. */
    val signals: List<String> =
        entries.map { "k${it.keyword.id}" } + likedSources.map { "f$it" }

    /** The score given how many films each signal has already placed. */
    fun score(used: Map<String, Int>): Double {
        val strengths = entries.map { it.weight } + likedSources.map { LIKED_FILM_WEIGHT }
        val pulls =
            strengths
                .mapIndexed { i, weight -> weight * REPEAT_DECAY.pow(used[signals[i]] ?: 0) }
                .sortedDescending()
        val keywordScore = pulls.withIndex().sumOf { (i, pull) -> pull * STACK_DECAY.pow(i) }
        return keywordScore * multiplier
    }
}

private val placementOrder =
    compareBy<Pair<Scored, Double>> { it.second }
        .thenBy { it.first.rating }
        .thenByDescending { it.first.movie.id }

/**
 * Greedy placement: take the best film under the current decay, charge its keywords, and
 * repeat. Quadratic, which at a few hundred candidates and a dozen keywords is nothing.
 */
private fun pickDiverse(
    pending: MutableList<Scored>,
    limit: Int,
): List<MovieCandidate> {
    val used = HashMap<String, Int>()
    val picked = ArrayList<MovieCandidate>()

    while (pending.isNotEmpty() && picked.size < limit) {
        val (best, score) = pending.map { it to it.score(used) }.maxWith(placementOrder)
        pending.remove(best)
        best.signals.forEach { used.merge(it, 1, Int::plus) }
        picked +=
            MovieCandidate(
                movie = best.movie,
                keywords = best.entries.map { it.keyword.name },
                becauseOf = (showsBehind(best.entries) + best.likedSources).distinct(),
                score = score,
            )
    }
    return picked
}

/**
 * The mean, over the film's genres, of how much of the library maps to each.
 *
 * A mean rather than a sum or a maximum: a film tagged with every genre would otherwise
 * win on breadth, and a sum or a maximum cannot tell a pure thriller from a thriller-musical
 * when the library holds no musicals.
 */
private fun genreAffinity(
    movie: MovieResult,
    profile: TasteProfile,
): Double {
    if (movie.genreIds.isEmpty()) return 0.0
    return movie.genreIds.sumOf { profile.genreShare[it] ?: 0.0 } / movie.genreIds.size
}

private fun ratingFactor(
    movie: MovieResult,
    options: MovieOptions,
): Double {
    val exponent = if (options.preferHighlyRated) RATING_EXPONENT_PREFERRED else RATING_EXPONENT
    return (weightedRating(movie.voteAverage, movie.voteCount) / RATING_PIVOT).pow(exponent)
}

/**
 * 1.0 for this year's films, decaying to [RECENCY_FLOOR]; 1.0 for everything when off.
 *
 * An undated film takes the floor: without a date there is no claim to recency to reward.
 * Ages are counted in days off [LocalDate], as everywhere else in the app.
 */
internal fun recencyFactor(
    movie: MovieResult,
    options: MovieOptions,
    today: LocalDate,
): Double {
    if (!options.preferRecent) return 1.0
    val released =
        movie.releaseDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return RECENCY_FLOOR
    val years = (ChronoUnit.DAYS.between(released, today) / DAYS_PER_YEAR).coerceAtLeast(0.0)
    return RECENCY_FLOOR + (1 - RECENCY_FLOOR) * 0.5.pow(years / RECENCY_HALF_LIFE_YEARS)
}

/** Shows and liked films behind the matched keywords, those behind more of them first. */
private fun showsBehind(entries: List<ProfileKeyword>): List<String> {
    val counts = LinkedHashMap<String, Int>()
    entries.forEach { entry ->
        (entry.shows + entry.likedFilms).forEach { counts.merge(it, 1, Int::plus) }
    }
    // Stable, so ties keep the profile's order.
    return counts.entries.sortedByDescending { it.value }.map { it.key }
}

/**
 * The row's second line: what matched, then which shows it came from.
 *
 * "Time travel, dystopia - like Dark and 1899". Two keywords and two shows, for the same
 * reason the show tab names two seeds: it is one line, and the tail changes nothing anyone
 * would act on.
 */
fun describeMovieReason(candidate: MovieCandidate): String {
    val keywords =
        candidate.keywords
            .take(2)
            .joinToString(", ")
            .replaceFirstChar { it.uppercase() }

    val shows = candidate.becauseOf
    val like =
        when (shows.size) {
            0 -> {
                ""
            }

            1 -> {
                "like ${shows[0]}"
            }

            2 -> {
                "like ${shows[0]} and ${shows[1]}"
            }

            else -> {
                val rest = shows.size - 2
                val others = if (rest == 1) "1 other" else "$rest others"
                "like ${shows[0]}, ${shows[1]} and $others"
            }
        }

    return listOf(keywords, like).filter { it.isNotEmpty() }.joinToString(" - ")
}

/** "2h 49m", "52m"; null when the runtime is unknown. */
fun formatMovieRuntime(minutes: Int?): String? {
    if (minutes == null || minutes <= 0) return null
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        hours == 0 -> "${rest}m"
        rest == 0 -> "${hours}h"
        else -> "${hours}h ${rest}m"
    }
}

private const val MINUTES_PER_HOUR = 60
