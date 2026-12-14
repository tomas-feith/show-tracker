package com.showtracker.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * The Movies tab's own rows: films hidden and films rated. Apart from [ShowDao] because
 * none of it is library data - nothing here is exported, refreshed or imported.
 */
@Dao
interface MovieDao {
    @Query("SELECT * FROM dismissed_movies ORDER BY dismissedAt DESC")
    fun observeDismissedMovies(): Flow<List<DismissedMovieEntity>>

    @Query("SELECT id FROM dismissed_movies")
    suspend fun dismissedMovieIds(): List<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun dismissMovie(entry: DismissedMovieEntity)

    @Query("DELETE FROM dismissed_movies WHERE id = :id")
    suspend fun undismissMovie(id: Int)

    @Query("DELETE FROM dismissed_movies")
    suspend fun clearDismissedMovies()

    @Query("SELECT * FROM movie_ratings ORDER BY ratedAt DESC")
    fun observeMovieRatings(): Flow<List<MovieRatingEntity>>

    @Query("SELECT * FROM movie_ratings ORDER BY ratedAt DESC")
    suspend fun movieRatings(): List<MovieRatingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun rateMovie(entry: MovieRatingEntity)

    /** Fills in keywords fetched after the rating was saved; 0 rows if it was forgotten since. */
    @Query("UPDATE movie_ratings SET keywords = :keywords WHERE id = :id")
    suspend fun setMovieRatingKeywords(
        id: Int,
        keywords: String,
    )

    @Query("DELETE FROM movie_ratings WHERE id = :id")
    suspend fun forgetMovieRating(id: Int)

    @Query("DELETE FROM movie_ratings")
    suspend fun clearMovieRatings()
}
