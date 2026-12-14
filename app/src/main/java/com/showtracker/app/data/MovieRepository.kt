package com.showtracker.app.data

import com.showtracker.app.domain.DismissedMovie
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
    private val dao: ShowDao,
) : MovieLibrary {
    override suspend fun all(): List<TrackedShow> = dao.getAll().map { it.toDomain() }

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
}
