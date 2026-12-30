package com.showtracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The library's headings, and what the boxes and the button on the show page do. */
class LibrarySectionTest {
    private val today: LocalDate = LocalDate.parse("2026-08-14")

    private val aired =
        listOf(
            Season(1, "Season 1", "2021-01-01", 10),
            Season(2, "Season 2", "2022-01-01", 10),
            Season(3, "Season 3", "2023-01-01", 10),
        )
    private val announced = Season(4, "Season 4", "2027-01-01", 10)

    private fun show(
        id: Int,
        name: String,
        watched: Int = 3,
        inProgress: Int? = null,
        status: String = "Returning Series",
    ) = TrackedShow(
        id = id,
        name = name,
        status = status,
        seasons = aired,
        watchedThroughSeason = watched,
        inProgressSeason = inProgress,
    )

    private val library =
        listOf(
            show(1, "Ended", status = "Ended"),
            show(2, "Behind", watched = 1),
            show(3, "Waiting"),
            show(4, "Watching", watched = 1, inProgress = 2),
            show(5, "Also behind", watched = 0),
        )

    @Test
    fun `the attention order is headed group by group, each group once`() {
        val ordered = sortLibrary(library, today, LibrarySort.ATTENTION)
        val sections = sectionLibrary(ordered, LibrarySort.ATTENTION, today)

        assertEquals(
            listOf(
                StateGroup.WATCHING,
                StateGroup.BEHIND,
                StateGroup.WAITING,
                StateGroup.ENDED,
            ),
            sections.map { it.group },
        )
        // Heading the list must not reorder it, or lose anything.
        assertEquals(ordered, sections.flatMap { it.shows })
    }

    @Test
    fun `any other order stays one list with no headings`() {
        val ordered = sortLibrary(library, today, LibrarySort.NAME)
        val section = sectionLibrary(ordered, LibrarySort.NAME, today).single()

        assertNull(section.group)
        assertEquals(ordered, section.shows)
    }

    @Test
    fun `an empty library has no sections`() {
        LibrarySort.entries.forEach {
            assertTrue(sectionLibrary(emptyList(), it, today).isEmpty())
        }
    }

    @Test
    fun `tapping a box always changes that box`() {
        for (mark in 0..3) {
            for (tapped in 1..3) {
                val was = tapped <= mark
                val now = tapped <= watchedAfterTap(mark, tapped)
                assertEquals("mark $mark, tapped $tapped", !was, now)
            }
        }
    }

    @Test
    fun `counts the seasons a tap changes, in both directions`() {
        val show = show(1, "Show").copy(seasons = aired + announced)

        assertEquals(3, seasonsChanged(show, from = 0, to = 3, today = today))
        assertEquals(2, seasonsChanged(show, from = 3, to = 1, today = today))
        assertEquals(1, seasonsChanged(show, from = 2, to = 3, today = today))
        assertEquals(0, seasonsChanged(show, from = 2, to = 2, today = today))
        // An unaired season was never watchable, so it is not one that changed.
        assertEquals(1, seasonsChanged(show, from = 2, to = 4, today = today))
    }

    @Test
    fun `next to watch is the earliest aired season not watched`() {
        assertEquals(1, nextToWatch(show(1, "New", watched = 0), today)?.seasonNumber)
        assertEquals(3, nextToWatch(show(1, "Behind", watched = 2), today)?.seasonNumber)

        val caughtUp = show(1, "Caught up").copy(seasons = aired + announced)
        assertNull(nextToWatch(caughtUp, today))
    }
}
