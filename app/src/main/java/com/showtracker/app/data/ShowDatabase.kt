package com.showtracker.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ShowEntity::class, SeasonEntity::class, DismissedEntity::class],
    version = ShowDatabase.VERSION,
    exportSchema = true,
)
abstract class ShowDatabase : RoomDatabase() {
    abstract fun showDao(): ShowDao

    companion object {
        const val VERSION = 9

        const val NAME = "shows.db"

        /**
         * Adds `shows.inProgressSeason`, the season the user is partway through.
         *
         * Nullable with no default, so every existing row becomes "nothing in progress",
         * which is exactly what was true before the column existed. A plain `ADD COLUMN`
         * leaves every other column, and so all of the user's progress, untouched.
         */
        private val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE shows ADD COLUMN inProgressSeason INTEGER")
                }
            }

        /**
         * Adds `shows.overview`, and the `dismissed` table behind "not interested".
         *
         * The column is NOT NULL with a `''` default so existing rows get the same value
         * a show with no synopsis would have, rather than a null the domain would have to
         * keep re-deciding about. The text is refetched on the next refresh, so the empty
         * string is a gap that closes itself rather than data that was lost.
         */
        private val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE shows ADD COLUMN overview TEXT NOT NULL DEFAULT ''",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS dismissed (" +
                            "id INTEGER NOT NULL, " +
                            "dismissedAt TEXT NOT NULL, " +
                            "PRIMARY KEY(id))",
                    )
                }
            }

        /**
         * Adds `dismissed.name`, so hidden shows can be listed and un-hidden by name.
         *
         * The table arrived one version ago and is empty on most installs, but the column
         * is added rather than the table recreated: a dismissal the user has already made
         * is a decision worth keeping, even if it comes back with a blank name.
         */
        private val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE dismissed ADD COLUMN name TEXT NOT NULL DEFAULT ''",
                    )
                }
            }

        /**
         * Adds the show metadata columns: score, genres, episode length, type, episode count.
         *
         * All six arrive as the "not known yet" value rather than as nulls the domain would
         * have to keep re-deciding about - 0, '' and, for the runtime alone, NULL, because
         * a 0-minute episode is a claim and an absent runtime is not. `LibraryViewModel`
         * refetches them on the first open after the upgrade, so the blanks close
         * themselves; nothing here is data that was lost.
         *
         * Six `ADD COLUMN`s rather than a table rebuild: every one of them is additive, and
         * a rebuild would put `watchedThroughSeason` - the one column that exists nowhere
         * else - through a copy it does not need to take.
         */
        private val MIGRATION_4_5 =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    listOf(
                        "voteAverage REAL NOT NULL DEFAULT 0",
                        "voteCount INTEGER NOT NULL DEFAULT 0",
                        "genres TEXT NOT NULL DEFAULT ''",
                        "episodeRunTime INTEGER",
                        "type TEXT NOT NULL DEFAULT ''",
                        "numberOfEpisodes INTEGER NOT NULL DEFAULT 0",
                    ).forEach { db.execSQL("ALTER TABLE shows ADD COLUMN $it") }
                }
            }

        /**
         * Adds `shows.favourite`, the user's star.
         *
         * NOT NULL defaulting to 0, so every existing row arrives unstarred - which is what
         * was true before the column existed, rather than a value that has to be guessed at
         * later. Unlike the metadata columns added at version 5, nothing refetches this:
         * TMDB has no opinion about the user's favourites, so `BACKFILL_VERSION` stays
         * where it is and no library refreshes itself on this upgrade.
         */
        private val MIGRATION_5_6 =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE shows ADD COLUMN favourite INTEGER NOT NULL DEFAULT 0",
                    )
                }
            }

        /**
         * Adds `dismissed_movies`, the films hidden from the Movies tab. The tab was removed
         * on 2026-12-15 and 8 -> 9 drops this table again, but a phone that installed
         * version 0.5 is on schema 8, so this step stays: a database still at 6 must walk
         * the same path to 9 that every other one did.
         */
        private val MIGRATION_6_7 =
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `dismissed_movies` (" +
                            "`id` INTEGER NOT NULL, " +
                            "`title` TEXT NOT NULL, " +
                            "`dismissedAt` TEXT NOT NULL, " +
                            "PRIMARY KEY(`id`))",
                    )
                }
            }

        /** Adds `movie_ratings`, the Movies tab's thumbs. Dropped again by 8 -> 9. */
        private val MIGRATION_7_8 =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `movie_ratings` (" +
                            "`id` INTEGER NOT NULL, " +
                            "`title` TEXT NOT NULL, " +
                            "`liked` INTEGER NOT NULL, " +
                            "`genreIds` TEXT NOT NULL, " +
                            "`keywords` TEXT, " +
                            "`ratedAt` TEXT NOT NULL, " +
                            "PRIMARY KEY(`id`))",
                    )
                }
            }

        /**
         * Drops the two movie tables. The Movies tab moved out to its own app
         * (`movie_recommender`), so nothing reads them. Only those tables go: shows,
         * seasons and show dismissals are untouched. Removing the feature had to be a
         * forward migration rather than a revert to schema 6, because Room refuses to
         * open a database newer than the code and destructive fallback is never on.
         */
        private val MIGRATION_8_9 =
            object : Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("DROP TABLE IF EXISTS `dismissed_movies`")
                    db.execSQL("DROP TABLE IF EXISTS `movie_ratings`")
                }
            }

        /**
         * Schema migrations, oldest first.
         *
         * Destructive fallback is deliberately never enabled. Most of what this database
         * holds could be refetched from TMDB, but `watchedThroughSeason` could not: it is
         * the user's own record of what they have seen, exists nowhere else, and a wipe
         * would silently reset every show to "not started".
         *
         * To add one:
         *  1. Change the entities and bump [VERSION].
         *  2. Add a `Migration(n, n + 1)` here with the SQL.
         *  3. `MigrationTest` will fail until the schema JSONs and the SQL agree.
         *
         * The exported schema JSONs under `app/schemas` are committed for exactly this
         * reason: they are what the migration test diffs against.
         */

        val MIGRATIONS: List<Migration> =
            listOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
            )

        @Volatile
        private var instance: ShowDatabase? = null

        fun get(context: Context): ShowDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context).also { instance = it }
            }

        private fun build(context: Context): ShowDatabase =
            Room
                .databaseBuilder(
                    context.applicationContext,
                    ShowDatabase::class.java,
                    NAME,
                ).apply { MIGRATIONS.forEach { addMigrations(it) } }
                .build()
    }
}
