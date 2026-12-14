package com.showtracker.app.domain

// What the user's thumbs on the Movies tab teach the ranking.
//
// Three channels, each a small nudge rather than an override, because a handful of ratings
// is thin evidence next to a whole library of shows:
//
// - Keywords. A liked film's keywords count as if one more show carried them, and can
//   enter the profile on their own quota even where no show does - which is how a like
//   widens the list rather than only reordering it. A disliked film halves the pull of
//   each of its keywords.
// - Liked films as seeds. TMDB does have a film-to-film recommender, and a liked film is
//   exactly the seed it wants: `/movie/{id}/recommendations` for the most recent likes
//   joins the keyword queries as another source of candidates.
// - Genres. Likes and dislikes lean the genre factor, smoothed so one rating cannot swing
//   a genre all the way.
//
// Disliked films never come back; liked ones stay in the list, marked, since a like on a
// film not yet seen means "I want this", and hiding it would be the opposite.

/** One thumb, with what is needed to learn from it offline. */
data class MovieRating(
    val id: Int,
    val title: String,
    val liked: Boolean,
    val genreIds: List<Int> = emptyList(),
    /**
     * The film's TMDB keywords; null while they have not been fetched yet (the rating is
     * saved even if that request fails, and the next load fills them in). Empty means
     * TMDB genuinely has none.
     */
    val keywords: List<Keyword>? = null,
    /** ISO timestamp. */
    val ratedAt: String = "",
)

/** How many keywords only liked films carry may join the profile, beyond the show quota. */
const val LIKED_KEYWORDS = 6

/** How many of the most recent likes are used as film-to-film seeds: one request each. */
const val LIKED_SEED_FILMS = 10

/** What one liked film adds to a keyword's weight: as much as one more show carrying it. */
internal const val LIKED_KEYWORD_WEIGHT = 1.0

/** What one disliked film multiplies a keyword's weight by. */
internal const val DISLIKE_DAMP = 0.5

/**
 * The pull of "TMDB recommends this for a film you liked": as strong as a keyword two of
 * your shows share. A direct film-to-film match is better evidence than a shared tag, but
 * one like should not outvote the whole library.
 */
internal const val LIKED_FILM_WEIGHT = 2.0

/** At most this much up or down on a film's score from the genre lean. */
private const val GENRE_FEEDBACK_WEIGHT = 0.5

/** Pseudo-counts that keep one rating from leaning a genre all the way. */
private const val GENRE_LEAN_PRIOR = 2.0

/** The liked films used as seeds, newest first. */
fun likedSeeds(ratings: List<MovieRating>): List<MovieRating> =
    ratings
        .filter { it.liked }
        .sortedByDescending { it.ratedAt }
        .take(LIKED_SEED_FILMS)

/** The films one liked film's recommendations returned. */
data class FilmHits(
    val likedTitle: String,
    val results: List<MovieResult>,
)

/**
 * Per movie genre, from -1 (only ever disliked) to 1 (only ever liked), smoothed by
 * [GENRE_LEAN_PRIOR]: one like leans a genre by a third, three by three fifths.
 */
fun genreLean(ratings: List<MovieRating>): Map<Int, Double> {
    val likes = HashMap<Int, Int>()
    val dislikes = HashMap<Int, Int>()
    ratings.forEach { rating ->
        val counts = if (rating.liked) likes else dislikes
        rating.genreIds.distinct().forEach { counts.merge(it, 1, Int::plus) }
    }
    return (likes.keys + dislikes.keys).associateWith { genre ->
        val up = likes[genre] ?: 0
        val down = dislikes[genre] ?: 0
        (up - down) / (up + down + GENRE_LEAN_PRIOR)
    }
}

/** 1 +/- [GENRE_FEEDBACK_WEIGHT] times the film's mean genre lean. */
internal fun genreFeedback(
    movie: MovieResult,
    profile: TasteProfile,
): Double {
    if (movie.genreIds.isEmpty() || profile.genreLean.isEmpty()) return 1.0
    val lean = movie.genreIds.sumOf { profile.genreLean[it] ?: 0.0 } / movie.genreIds.size
    return 1 + GENRE_FEEDBACK_WEIGHT * lean
}
