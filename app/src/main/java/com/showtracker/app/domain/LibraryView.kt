package com.showtracker.app.domain

import java.time.LocalDate

/** How the library is laid out. Remembered between launches, like [LibrarySort]. */
enum class LibraryLayout(
    val label: String,
) {
    LIST("List"),
    POSTERS("Posters"),
}

/** A run of shows under one heading. [group] is null when the list has no headings. */
data class LibrarySection(
    val group: StateGroup?,
    val shows: List<TrackedShow>,
)

/**
 * Break an already sorted library into headed sections.
 *
 * Only for [LibrarySort.ATTENTION], whose order already runs group by group. Under any other
 * order a heading would either repeat every few rows or undo the order that was asked for,
 * so those come back as one section with no heading.
 */
fun sectionLibrary(
    ordered: List<TrackedShow>,
    sort: LibrarySort,
    today: LocalDate,
): List<LibrarySection> {
    if (ordered.isEmpty()) return emptyList()
    if (sort != LibrarySort.ATTENTION) return listOf(LibrarySection(null, ordered))

    return ordered
        .groupBy { stateGroup(it, today) }
        .map { (group, shows) -> LibrarySection(group, shows) }
}

/**
 * The watched-through mark after season [tapped]'s box is tapped.
 *
 * Progress is one mark, not a tick per season, so ticking a season ticks the ones before it
 * and clearing one clears the ones after it.
 */
fun watchedAfterTap(
    watchedThrough: Int,
    tapped: Int,
): Int = if (tapped <= watchedThrough) tapped - 1 else tapped

/** How many aired seasons change state when the mark moves from [from] to [to]. */
fun seasonsChanged(
    show: TrackedShow,
    from: Int,
    to: Int,
    today: LocalDate,
): Int {
    val moved = (minOf(from, to) + 1)..maxOf(from, to)
    return realSeasons(show.seasons).count { it.seasonNumber in moved && hasAired(it, today) }
}

/** The first aired season not yet watched, which is the one to put on next. */
fun nextToWatch(
    show: TrackedShow,
    today: LocalDate,
): Season? =
    realSeasons(show.seasons)
        .filter { hasAired(it, today) && it.seasonNumber > show.watchedThroughSeason }
        .minByOrNull { it.seasonNumber }
