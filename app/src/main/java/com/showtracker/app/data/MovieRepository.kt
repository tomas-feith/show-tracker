package com.showtracker.app.data

import com.showtracker.app.domain.DismissedMovie
import com.showtracker.app.domain.Keyword
import com.showtracker.app.domain.MovieRating
import com.showtracker.app.domain.TrackedShow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The movie tab's view of the database: the library it profiles, read-only, and the films
 * it has been told to hide.
 *
 * Apart from [LibraryRepository] because movies are not library data - nothing here is
 * tracked, exported or refreshed - and the hides are the only rows it owns.
 */
class MovieRepository(
    private val shows: ShowDao,
    private val dao: MovieDao,
) : MovieLibrary {
    override suspend fun all(): List<TrackedShow> = shows.getAll().map { it.toDomain() }

    override suspend fun dismissedMovieIds(): Set<Int> = dao.dismissedMovieIds().toSet()

    /** Hidden movies, newest first. */
    fun observeDismissedMovies(): Flow<List<DismissedMovie>> =
        dao.observeDismissedMovies().map { entries ->
            entries.map { DismissedMovie(it.id, it.title, it.dismissedAt) }
        }

    override suspend fun dismissMovie(
        id: Int,
        title: String,
        at: String,
    ) {
        dao.dismissMovie(DismissedMovieEntity(id, title, at))
    }

    suspend fun undismissMovie(id: Int) {
        dao.undismissMovie(id)
    }

    suspend fun clearDismissedMovies() {
        dao.clearDismissedMovies()
    }

    override fun observeMovieRatings(): Flow<List<MovieRating>> =
        dao.observeMovieRatings().map { rows -> rows.map { it.toDomain() } }

    override suspend fun movieRatings(): List<MovieRating> =
        dao.movieRatings().map { it.toDomain() }

    override suspend fun rateMovie(rating: MovieRating) {
        dao.rateMovie(rating.toEntity())
    }

    override suspend fun setMovieRatingKeywords(
        id: Int,
        keywords: List<Keyword>,
    ) {
        dao.setMovieRatingKeywords(id, encodeKeywords(keywords).orEmpty())
    }

    override suspend fun forgetMovieRating(id: Int) {
        dao.forgetMovieRating(id)
    }

    suspend fun clearMovieRatings() {
        dao.clearMovieRatings()
    }
}
