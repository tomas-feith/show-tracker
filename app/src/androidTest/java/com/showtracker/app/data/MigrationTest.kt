package com.showtracker.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * Guards the upgrade path for the database holding the user's watch progress.
 *
 * `watchedThroughSeason` exists nowhere else - every other column could be refetched from
 * TMDB - and destructive fallback is deliberately disabled, so a missing or wrong migration
 * means a crash on launch rather than a silent reset. This test makes that a build failure.
 *
 * The schema JSONs under `app/schemas` are what [MigrationTestHelper] replays against, so
 * they are committed; a missing export would leave these tests with nothing to diff.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private companion object {
        const val TEST_DB = "migration-test.db"

        val MIGRATIONS = ShowDatabase.MIGRATIONS.toTypedArray()
    }

    @get:Rule
    val helper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            ShowDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory(),
        )

    /**
     * The migration that adds `inProgressSeason` must not disturb a single existing row.
     *
     * This is the first real upgrade an installed library will take, and the only copy of
     * `watchedThroughSeason` is in it. The new column has to arrive as NULL - "nothing in
     * progress" - which is what was true before it existed.
     */
    @Test
    @Throws(IOException::class)
    fun addingInProgressSeasonKeepsExistingProgress() {
        helper.createDatabase(TEST_DB, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, posterPath, firstAirDate, status,
                     watchedThroughSeason, knownAiredSeason, addedAt, lastCheckedAt)
                VALUES (1, 'Shōgun', NULL, '2024-02-27', 'Returning Series',
                        3, 4, '2026-01-05T10:00:00.000Z', NULL)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 2, true, *MIGRATIONS)

        val query =
            "SELECT name, watchedThroughSeason, knownAiredSeason, inProgressSeason " +
                "FROM shows WHERE id = 1"

        db.query(query).use { cursor ->
            assertTrue("the row did not survive the migration", cursor.moveToFirst())
            assertEquals("Shōgun", cursor.getString(0))
            assertEquals("watch progress was disturbed", 3, cursor.getInt(1))
            assertEquals(4, cursor.getInt(2))
            assertTrue("inProgressSeason should arrive null", cursor.isNull(3))
        }
    }

    /**
     * Adding the synopsis column and the dismissals table must leave progress alone.
     *
     * This is the migration that will run against the live library on the next install, so
     * what it asserts is the thing that cannot be refetched: `watchedThroughSeason`, and
     * the in-progress marker added at version 2, both unchanged either side of it.
     */
    @Test
    @Throws(IOException::class)
    fun addingOverviewAndDismissalsKeepsExistingProgress() {
        helper.createDatabase(TEST_DB, 2).use { db ->
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, posterPath, firstAirDate, status, watchedThroughSeason,
                     inProgressSeason, knownAiredSeason, addedAt, lastCheckedAt)
                VALUES (1, 'Shōgun', NULL, '2024-02-27', 'Returning Series',
                        3, 4, 4, '2026-01-05T10:00:00.000Z', NULL)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 3, true, *MIGRATIONS)

        val query =
            "SELECT watchedThroughSeason, inProgressSeason, knownAiredSeason, overview " +
                "FROM shows WHERE id = 1"

        db.query(query).use { cursor ->
            assertTrue("the row did not survive the migration", cursor.moveToFirst())
            assertEquals("watch progress was disturbed", 3, cursor.getInt(0))
            assertEquals("the in-progress marker was disturbed", 4, cursor.getInt(1))
            assertEquals(4, cursor.getInt(2))
            // Empty rather than null: the domain treats a missing synopsis as "", and the
            // next refresh fills it in from TMDB.
            assertEquals("", cursor.getString(3))
        }

        db.query("SELECT COUNT(*) FROM dismissed").use { cursor ->
            assertTrue("dismissed table missing after migration", cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    /**
     * Adding `dismissed.name` must keep the dismissals already made.
     *
     * A dismissal is a decision the user made, so the row survives the upgrade even though
     * it comes back with a blank name - which the settings list renders as the id rather
     * than as an empty row with a button.
     */
    @Test
    @Throws(IOException::class)
    fun addingDismissedNameKeepsExistingDismissals() {
        helper.createDatabase(TEST_DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO dismissed (id, dismissedAt) VALUES (42, '2026-08-22T10:00:00Z')",
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 4, true, *MIGRATIONS)

        db.query("SELECT id, name, dismissedAt FROM dismissed WHERE id = 42").use { cursor ->
            assertTrue("the dismissal did not survive the migration", cursor.moveToFirst())
            assertEquals(42, cursor.getInt(0))
            assertEquals("", cursor.getString(1))
            assertEquals("2026-08-22T10:00:00Z", cursor.getString(2))
        }
    }

    /**
     * Adding the metadata columns must leave progress alone, and must leave every existing
     * row holding "not fetched yet" rather than a value it never had.
     *
     * This is the migration the live library takes on the next install, so what it asserts
     * first is the column that exists nowhere else: `watchedThroughSeason`, unchanged.
     */
    @Test
    @Throws(IOException::class)
    fun addingShowMetadataKeepsExistingProgress() {
        helper.createDatabase(TEST_DB, 4).use { db ->
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, overview, posterPath, firstAirDate, status,
                     watchedThroughSeason, inProgressSeason, knownAiredSeason,
                     addedAt, lastCheckedAt)
                VALUES (1, 'Shōgun', 'An overview.', NULL, '2024-02-27', 'Returning Series',
                        3, 4, 4, '2026-01-05T10:00:00.000Z', NULL)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 5, true, *MIGRATIONS)

        val query =
            "SELECT watchedThroughSeason, inProgressSeason, knownAiredSeason, overview, " +
                "voteAverage, voteCount, genres, episodeRunTime, type, numberOfEpisodes " +
                "FROM shows WHERE id = 1"

        db.query(query).use { cursor ->
            assertTrue("the row did not survive the migration", cursor.moveToFirst())
            assertEquals("watch progress was disturbed", 3, cursor.getInt(0))
            assertEquals("the in-progress marker was disturbed", 4, cursor.getInt(1))
            assertEquals(4, cursor.getInt(2))
            assertEquals("the synopsis was disturbed", "An overview.", cursor.getString(3))

            assertEquals("a score nobody voted on is 0", 0.0, cursor.getDouble(4), 0.001)
            assertEquals(0, cursor.getInt(5))
            assertEquals("", cursor.getString(6))
            // Null, not 0: an unknown episode length must not read as a zero-minute one.
            assertTrue("episodeRunTime should arrive null", cursor.isNull(7))
            assertEquals("", cursor.getString(8))
            assertEquals(0, cursor.getInt(9))
        }
    }

    /**
     * Adding the star must leave progress alone, and must leave every existing show
     * unstarred.
     *
     * The star is the user's own data, like the watermark and unlike everything TMDB
     * sends, so there is no refresh that would put back a wrong value here: whatever this
     * migration writes is what the user is left with.
     */
    @Test
    @Throws(IOException::class)
    fun addingFavouriteKeepsExistingProgress() {
        helper.createDatabase(TEST_DB, 5).use { db ->
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, overview, posterPath, firstAirDate, status,
                     watchedThroughSeason, inProgressSeason, knownAiredSeason,
                     addedAt, lastCheckedAt, voteAverage, voteCount, genres,
                     episodeRunTime, type, numberOfEpisodes)
                VALUES (1, 'Shōgun', 'An overview.', NULL, '2024-02-27', 'Returning Series',
                        3, 4, 4, '2026-01-05T10:00:00.000Z', NULL, 8.4, 4321, 'Drama',
                        55, 'Miniseries', 10)
                """.trimIndent(),
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 6, true, *MIGRATIONS)

        val query =
            "SELECT watchedThroughSeason, inProgressSeason, voteAverage, favourite " +
                "FROM shows WHERE id = 1"

        db.query(query).use { cursor ->
            assertTrue("the row did not survive the migration", cursor.moveToFirst())
            assertEquals("watch progress was disturbed", 3, cursor.getInt(0))
            assertEquals("the in-progress marker was disturbed", 4, cursor.getInt(1))
            assertEquals("the score was disturbed", 8.4, cursor.getDouble(2), 0.001)
            assertEquals("nothing was starred before there was a star", 0, cursor.getInt(3))
        }
    }

    /**
     * The movie dismissals table arrives empty and leaves the shows, and the show
     * dismissals, exactly as they were.
     */
    @Test
    @Throws(IOException::class)
    fun addingDismissedMoviesKeepsExistingData() {
        helper.createDatabase(TEST_DB, 6).use { db ->
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, overview, posterPath, firstAirDate, status,
                     watchedThroughSeason, inProgressSeason, knownAiredSeason,
                     addedAt, lastCheckedAt, voteAverage, voteCount, genres,
                     episodeRunTime, type, numberOfEpisodes, favourite)
                VALUES (1, 'Shōgun', 'An overview.', NULL, '2024-02-27', 'Returning Series',
                        3, 4, 4, '2026-01-05T10:00:00.000Z', NULL, 8.4, 4321, 'Drama',
                        55, 'Miniseries', 10, 1)
                """.trimIndent(),
            )
            db.execSQL(
                "INSERT INTO dismissed (id, name, dismissedAt) " +
                    "VALUES (9, 'Hidden show', '2026-02-01T00:00:00Z')",
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 7, true, *MIGRATIONS)

        db.query("SELECT watchedThroughSeason, favourite FROM shows WHERE id = 1").use { cursor ->
            assertTrue("the row did not survive the migration", cursor.moveToFirst())
            assertEquals("watch progress was disturbed", 3, cursor.getInt(0))
            assertEquals("the star was disturbed", 1, cursor.getInt(1))
        }
        db.query("SELECT name FROM dismissed WHERE id = 9").use { cursor ->
            assertTrue("a show dismissal was lost", cursor.moveToFirst())
            assertEquals("Hidden show", cursor.getString(0))
        }
        db.query("SELECT COUNT(*) FROM dismissed_movies").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    /** The ratings table arrives empty; the movie dismissals before it are untouched. */
    @Test
    @Throws(IOException::class)
    fun addingMovieRatingsKeepsExistingData() {
        helper.createDatabase(TEST_DB, 7).use { db ->
            db.execSQL(
                "INSERT INTO dismissed_movies (id, title, dismissedAt) " +
                    "VALUES (27205, 'Inception', '2026-12-14T00:00:00Z')",
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 8, true, *MIGRATIONS)

        db.query("SELECT title FROM dismissed_movies WHERE id = 27205").use { cursor ->
            assertTrue("a movie dismissal was lost", cursor.moveToFirst())
            assertEquals("Inception", cursor.getString(0))
        }
        db.query("SELECT COUNT(*) FROM movie_ratings").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
    }

    @Test
    @Throws(IOException::class)
    fun currentSchemaOpensCleanly() {
        helper.createDatabase(TEST_DB, ShowDatabase.VERSION).use { db ->
            assertTrue("shows table missing", db.hasTable("shows"))
            assertTrue("seasons table missing", db.hasTable("seasons"))
            assertTrue("dismissed table missing", db.hasTable("dismissed"))
            assertFalse("dismissed_movies should be gone", db.hasTable("dismissed_movies"))
            assertFalse("movie_ratings should be gone", db.hasTable("movie_ratings"))
        }
    }

    /**
     * Removing the Movies tab drops its two tables and nothing else. This is the upgrade
     * the phone takes: it was on schema 8 when the tab went.
     */
    @Test
    @Throws(IOException::class)
    fun droppingMovieTablesKeepsShows() {
        helper.createDatabase(TEST_DB, 8).use { db ->
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, overview, posterPath, firstAirDate, status,
                     watchedThroughSeason, inProgressSeason, knownAiredSeason,
                     addedAt, lastCheckedAt, voteAverage, voteCount, genres,
                     episodeRunTime, type, numberOfEpisodes, favourite)
                VALUES (1, 'Shōgun', 'An overview.', NULL, '2024-02-27', 'Returning Series',
                        3, 4, 4, '2026-01-05T10:00:00.000Z', NULL, 8.4, 4321, 'Drama',
                        55, 'Miniseries', 10, 1)
                """.trimIndent(),
            )
            db.execSQL(
                "INSERT INTO seasons (showId, seasonNumber, name, airDate, episodeCount) " +
                    "VALUES (1, 1, 'Season 1', '2024-02-27', 10)",
            )
            db.execSQL(
                "INSERT INTO dismissed (id, name, dismissedAt) " +
                    "VALUES (9, 'Hidden show', '2026-02-01T00:00:00Z')",
            )
            db.execSQL(
                "INSERT INTO movie_ratings (id, title, liked, genreIds, keywords, ratedAt) " +
                    "VALUES (27205, 'Inception', 1, '878', NULL, '2026-12-14T00:00:00Z')",
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 9, true, *MIGRATIONS)

        val showQuery = "SELECT name, watchedThroughSeason, favourite FROM shows WHERE id = 1"
        db.query(showQuery).use { cursor ->
            assertTrue("the show did not survive the migration", cursor.moveToFirst())
            assertEquals("Shōgun", cursor.getString(0))
            assertEquals("watch progress was disturbed", 3, cursor.getInt(1))
            assertEquals("the star was disturbed", 1, cursor.getInt(2))
        }
        db.query("SELECT COUNT(*) FROM seasons WHERE showId = 1").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("a season was lost", 1, cursor.getInt(0))
        }
        db.query("SELECT name FROM dismissed WHERE id = 9").use { cursor ->
            assertTrue("a show dismissal was lost", cursor.moveToFirst())
            assertEquals("Hidden show", cursor.getString(0))
        }
        assertFalse(db.hasTable("dismissed_movies"))
        assertFalse(db.hasTable("movie_ratings"))
    }

    /**
     * A season row must not outlive the show it belongs to.
     *
     * The cascade is what stops a removed show leaving orphan seasons behind, and an orphan
     * would be invisible until it silently rejoined a future show that reused the id.
     */
    @Test
    @Throws(IOException::class)
    fun deletingAShowCascadesToItsSeasons() {
        helper.createDatabase(TEST_DB, ShowDatabase.VERSION).use { db ->
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL(
                """
                INSERT INTO shows
                    (id, name, posterPath, firstAirDate, status,
                     watchedThroughSeason, knownAiredSeason, addedAt, lastCheckedAt)
                VALUES (1, 'Shōgun', NULL, '2024-02-27', 'Returning Series',
                        0, 1, '2026-01-05T10:00:00.000Z', NULL)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO seasons (showId, seasonNumber, name, airDate, episodeCount)
                VALUES (1, 1, 'Season 1', '2024-02-27', 10)
                """.trimIndent(),
            )

            db.execSQL("DELETE FROM shows WHERE id = 1")

            db.query("SELECT COUNT(*) FROM seasons WHERE showId = 1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("season rows outlived their show", 0, cursor.getInt(0))
            }
        }
    }

    /**
     * Every migration in [ShowDatabase.MIGRATIONS] must be contiguous and land exactly on
     * the declared version. A gap here would fail at runtime on a real upgrade.
     */
    @Test
    fun migrationsCoverEveryVersion() {
        val migrations = ShowDatabase.MIGRATIONS.sortedBy { it.startVersion }

        var version = 1
        migrations.forEach { migration ->
            assertEquals(
                "migration ${migration.startVersion}->${migration.endVersion} " +
                    "does not follow version $version",
                version,
                migration.startVersion,
            )
            version = migration.endVersion
        }

        assertEquals(
            "MIGRATIONS must reach the declared database version",
            ShowDatabase.VERSION,
            version,
        )
    }

    private fun SupportSQLiteDatabase.hasTable(name: String): Boolean =
        query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(name))
            .use { it.count > 0 }
}
