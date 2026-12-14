package com.showtracker.app.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.showtracker.app.domain.EpisodeRef
import com.showtracker.app.domain.Keyword
import com.showtracker.app.domain.MovieRating
import com.showtracker.app.domain.Season
import com.showtracker.app.domain.TrackedShow

/**
 * Dates stay as `YYYY-MM-DD` strings rather than becoming epoch days.
 *
 * habit_tracker stores dates as epoch days so SQL can compare and range over them, which
 * is right there because its queries filter by date. Nothing here does: a show is always
 * loaded whole and every date decision happens in [com.showtracker.app.domain] against
 * today's calendar. Keeping the strings means the row, the TMDB response and the export
 * file all carry the identical value, so nothing can be lost or reinterpreted in between.
 */
@Entity(tableName = "shows")
data class ShowEntity(
    @PrimaryKey val id: Int,
    val name: String,
    /**
     * TMDB's synopsis. Added at schema version 3; "" where TMDB has none.
     *
     * The default is declared here as well as in the migration's `ADD COLUMN`, so a table
     * created fresh and one migrated into version 3 are identical rather than merely
     * compatible. Without it the two differ - only the migrated table has the default -
     * and any SQL that omits the column works on an upgraded install while failing on a
     * new one.
     */
    @ColumnInfo(defaultValue = "")
    val overview: String,
    val posterPath: String?,
    val firstAirDate: String?,
    val status: String,
    @Embedded(prefix = "last_") val lastEpisode: EpisodeColumns = EpisodeColumns(),
    @Embedded(prefix = "next_") val nextEpisode: EpisodeColumns = EpisodeColumns(),
    val watchedThroughSeason: Int,
    /** Null when no season is in progress. Added at schema version 2. */
    val inProgressSeason: Int?,
    val knownAiredSeason: Int,
    val addedAt: String,
    val lastCheckedAt: String?,
    /**
     * TMDB's score and vote count. Added at schema version 5, 0 for rows that predate it -
     * the same value a show with no votes carries, and the next refresh fills both in.
     */
    @ColumnInfo(defaultValue = "0")
    val voteAverage: Double,
    @ColumnInfo(defaultValue = "0")
    val voteCount: Int,
    /**
     * Genre names joined by [GENRE_SEPARATOR] rather than given their own table.
     *
     * The seasons table exists because a season is a nested object with fields that can
     * change shape, and a JSON blob of those would have been unmigratable. A genre is a
     * bare string, so the argument does not carry over, and nothing queries by genre: the
     * library screen filters in the domain, on shows already loaded whole. A join table
     * would be the right answer the day a SQL `WHERE genre = ?` is wanted.
     */
    @ColumnInfo(defaultValue = "")
    val genres: String,
    /** Minutes, or null where TMDB offered nothing usable. See `ShowDetail.episodeRunTime`. */
    val episodeRunTime: Int?,
    @ColumnInfo(defaultValue = "")
    val type: String,
    @ColumnInfo(defaultValue = "0")
    val numberOfEpisodes: Int,
    /**
     * The user's star. Added at schema version 6, false for every row that predates it -
     * which is the truth: nothing was starred before there was a star.
     *
     * Unlike the metadata columns, no refresh fills this in, because TMDB is not the source
     * of it. That is also why [com.showtracker.app.ui.LibraryViewModel.BACKFILL_VERSION]
     * was not bumped for it.
     */
    @ColumnInfo(defaultValue = "0")
    val favourite: Boolean,
)

/**
 * The columns a refresh may write, and no others.
 *
 * A refresh reads the library, spends seconds in TMDB, and writes back what it merged. If
 * it writes whole rows, everything the user did in those seconds is overwritten by the
 * snapshot it started from: a star tapped mid-refresh comes back off, a season marked
 * watched comes back unwatched. Room's partial update takes this instead, so the SQL names
 * only the columns TMDB is the source of and the user's three - `watchedThroughSeason`,
 * `inProgressSeason`, `favourite` - are not in the statement at all.
 *
 * `knownAiredSeason` and `lastCheckedAt` are here because they belong to the refresh
 * itself: they record what it saw and when. `addedAt` is not, because nothing after the
 * first save has any business changing it.
 *
 * Every field must exist on [ShowEntity] with the same name and type, and the primary key
 * has to be present for Room to find the row.
 */
data class RefreshedShow(
    val id: Int,
    val name: String,
    val overview: String,
    val posterPath: String?,
    val firstAirDate: String?,
    val status: String,
    @Embedded(prefix = "last_") val lastEpisode: EpisodeColumns,
    @Embedded(prefix = "next_") val nextEpisode: EpisodeColumns,
    val knownAiredSeason: Int,
    val lastCheckedAt: String?,
    val voteAverage: Double,
    val voteCount: Int,
    val genres: String,
    val episodeRunTime: Int?,
    val type: String,
    val numberOfEpisodes: Int,
)

fun TrackedShow.toRefreshed(): RefreshedShow =
    RefreshedShow(
        id = id,
        name = name,
        overview = overview,
        posterPath = posterPath,
        firstAirDate = firstAirDate,
        status = status,
        lastEpisode = lastEpisode.toColumns(),
        nextEpisode = nextEpisode.toColumns(),
        knownAiredSeason = knownAiredSeason,
        lastCheckedAt = lastCheckedAt,
        voteAverage = voteAverage,
        voteCount = voteCount,
        genres = encodeGenres(genres),
        episodeRunTime = episodeRunTime,
        type = type,
        numberOfEpisodes = numberOfEpisodes,
    )

/**
 * What separates genre names in the stored column.
 *
 * U+001F, the ASCII unit separator, rather than a printable character. A pipe or a comma
 * only works while no genre name contains one, which is a bet on TMDB's list never
 * changing - and losing it would be silent, splitting one genre into two that do not
 * exist. A control character cannot appear in a name TMDB means to display, so the
 * round trip holds whatever it adds.
 *
 * [encodeGenres] strips it anyway. A separator inside a value is the one input this
 * encoding cannot represent, and dropping it costs a character nothing could render,
 * whereas keeping it would corrupt the neighbouring tags.
 */
private const val GENRE_SEPARATOR = "\u001F"

/**
 * `split` on an empty string yields one empty element, not none, so a show with no genres
 * would come back holding a single blank tag - which the detail screen would draw as an
 * empty chip.
 */
internal fun decodeGenres(stored: String): List<String> =
    if (stored.isEmpty()) emptyList() else stored.split(GENRE_SEPARATOR)

internal fun encodeGenres(genres: List<String>): String =
    genres.joinToString(GENRE_SEPARATOR) { it.replace(GENRE_SEPARATOR, "") }

/**
 * The columns of an episode marker, all nullable.
 *
 * Deliberately embedded non-null with nullable columns rather than as a nullable
 * `@Embedded`. Room decides a nullable embedded is absent only when every one of its
 * columns is null, which makes "no next episode" and "an episode whose fields happen to be
 * null" the same state. Being explicit here removes the ambiguity: [toDomain] returns null
 * unless the identifying fields are both present. It matters - `nextEpisode` is null for
 * 89% of a real library.
 */
data class EpisodeColumns(
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val name: String? = null,
    val airDate: String? = null,
) {
    fun toDomain(): EpisodeRef? {
        val season = seasonNumber ?: return null
        val episode = episodeNumber ?: return null
        return EpisodeRef(season, episode, name.orEmpty(), airDate)
    }
}

fun EpisodeRef?.toColumns(): EpisodeColumns =
    if (this == null) {
        EpisodeColumns()
    } else {
        EpisodeColumns(seasonNumber, episodeNumber, name, airDate)
    }

/**
 * A season, as its own row rather than a JSON blob on the show.
 *
 * A blob column would have reintroduced the unversioned-nested-shape problem that leaving
 * AsyncStorage was meant to solve: the outer table would be migratable and the seasons
 * inside it would not. A real library is 262 seasons across 80 shows, up to 19 on one, so
 * the table stays small either way.
 *
 * The primary key is (showId, seasonNumber) because that pair is what identifies a season;
 * a surrogate id would allow the same season twice.
 */
@Entity(
    tableName = "seasons",
    primaryKeys = ["showId", "seasonNumber"],
    foreignKeys = [
        ForeignKey(
            entity = ShowEntity::class,
            parentColumns = ["id"],
            childColumns = ["showId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("showId")],
)
data class SeasonEntity(
    val showId: Int,
    val seasonNumber: Int,
    val name: String,
    val airDate: String?,
    val episodeCount: Int,
)

/** A show and its seasons, which is the only way a show is ever read. */
data class ShowWithSeasons(
    @Embedded val show: ShowEntity,
    @Relation(parentColumn = "id", entityColumn = "showId")
    val seasons: List<SeasonEntity>,
)

fun ShowWithSeasons.toDomain(): TrackedShow =
    TrackedShow(
        id = show.id,
        name = show.name,
        overview = show.overview,
        posterPath = show.posterPath,
        firstAirDate = show.firstAirDate,
        status = show.status,
        // Ordered here rather than in SQL so every read is consistent regardless of which
        // query produced it. The domain never assumes an order, but a stable one makes
        // equality checks and test failures readable.
        seasons =
            seasons
                .sortedBy { it.seasonNumber }
                .map { Season(it.seasonNumber, it.name, it.airDate, it.episodeCount) },
        lastEpisode = show.lastEpisode.toDomain(),
        nextEpisode = show.nextEpisode.toDomain(),
        watchedThroughSeason = show.watchedThroughSeason,
        inProgressSeason = show.inProgressSeason,
        knownAiredSeason = show.knownAiredSeason,
        addedAt = show.addedAt,
        lastCheckedAt = show.lastCheckedAt,
        voteAverage = show.voteAverage,
        voteCount = show.voteCount,
        genres = decodeGenres(show.genres),
        episodeRunTime = show.episodeRunTime,
        type = show.type,
        numberOfEpisodes = show.numberOfEpisodes,
        favourite = show.favourite,
    )

fun TrackedShow.toEntity(): ShowEntity =
    ShowEntity(
        id = id,
        name = name,
        overview = overview,
        posterPath = posterPath,
        firstAirDate = firstAirDate,
        status = status,
        lastEpisode = lastEpisode.toColumns(),
        nextEpisode = nextEpisode.toColumns(),
        watchedThroughSeason = watchedThroughSeason,
        inProgressSeason = inProgressSeason,
        knownAiredSeason = knownAiredSeason,
        addedAt = addedAt,
        lastCheckedAt = lastCheckedAt,
        voteAverage = voteAverage,
        voteCount = voteCount,
        genres = encodeGenres(genres),
        episodeRunTime = episodeRunTime,
        type = type,
        numberOfEpisodes = numberOfEpisodes,
        favourite = favourite,
    )

/**
 * A suggestion the user said no to.
 *
 * Its own table rather than a flag on `shows`, because a dismissed show is precisely one
 * that is *not* in the library: storing it as a show would put it in every query that
 * means "what am I following".
 */
@Entity(tableName = "dismissed")
data class DismissedEntity(
    @PrimaryKey val id: Int,
    /**
     * The show's name as it was when dismissed.
     *
     * Stored rather than looked up, so the "hidden shows" list can be rendered offline and
     * without a TMDB request per entry. A dismissal is a decision about a name the user
     * read; keeping that name is also what makes undoing one an informed choice rather
     * than a guess at an id. Added at schema version 4; "" for rows dismissed before it.
     */
    @ColumnInfo(defaultValue = "")
    val name: String,
    val dismissedAt: String,
)

/**
 * A suggested movie the user said no to - or has already seen, which from the tab's point
 * of view is the same answer.
 *
 * Not a column on `dismissed`: show and movie ids are separate TMDB sequences that overlap,
 * so a shared table keyed by id would let hiding a film silently hide an unrelated show.
 * Added at schema version 7. Movies are never tracked, so this is the only movie data the
 * app keeps.
 */
@Entity(tableName = "dismissed_movies")
data class DismissedMovieEntity(
    @PrimaryKey val id: Int,
    /** Stored for the same reason as [DismissedEntity.name]: an un-hide list needs names. */
    val title: String,
    val dismissedAt: String,
)

/**
 * A thumb on a suggested film. See `domain/MovieFeedback.kt` for what the ranking does
 * with it.
 *
 * The film's genres and keywords are stored with the rating rather than looked up at
 * ranking time: learning from twenty ratings should not cost twenty requests on every
 * load. Both are joined with control characters, as `shows.genres` is, since nothing
 * queries by them. Added at schema version 8.
 */
@Entity(tableName = "movie_ratings")
data class MovieRatingEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val liked: Boolean,
    /** Movie genre ids joined by [GENRE_SEPARATOR]. */
    val genreIds: String,
    /**
     * Keywords as `id` U+001E `name`, joined by [GENRE_SEPARATOR]; null until fetched,
     * which is distinct from "" - fetched, and TMDB has none.
     */
    val keywords: String?,
    val ratedAt: String,
)

private const val KEYWORD_ID_SEPARATOR = "\u001E"

internal fun encodeKeywords(keywords: List<Keyword>?): String? =
    keywords?.joinToString(GENRE_SEPARATOR) { keyword ->
        val name = keyword.name.replace(GENRE_SEPARATOR, "").replace(KEYWORD_ID_SEPARATOR, "")
        "${keyword.id}$KEYWORD_ID_SEPARATOR$name"
    }

internal fun decodeKeywords(stored: String?): List<Keyword>? =
    stored?.let { text ->
        if (text.isEmpty()) {
            emptyList()
        } else {
            text.split(GENRE_SEPARATOR).mapNotNull { entry ->
                val id = entry.substringBefore(KEYWORD_ID_SEPARATOR).toIntOrNull()
                id?.let { Keyword(it, entry.substringAfter(KEYWORD_ID_SEPARATOR)) }
            }
        }
    }

fun MovieRatingEntity.toDomain(): MovieRating =
    MovieRating(
        id = id,
        title = title,
        liked = liked,
        genreIds = decodeGenres(genreIds).mapNotNull { it.toIntOrNull() },
        keywords = decodeKeywords(keywords),
        ratedAt = ratedAt,
    )

fun MovieRating.toEntity(): MovieRatingEntity =
    MovieRatingEntity(
        id = id,
        title = title,
        liked = liked,
        genreIds = encodeGenres(genreIds.map { it.toString() }),
        keywords = encodeKeywords(keywords),
        ratedAt = ratedAt,
    )

fun TrackedShow.toSeasonEntities(): List<SeasonEntity> =
    seasons.map { SeasonEntity(id, it.seasonNumber, it.name, it.airDate, it.episodeCount) }
