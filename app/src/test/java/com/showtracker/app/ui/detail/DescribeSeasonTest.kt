package com.showtracker.app.ui.detail

import com.showtracker.app.domain.Season
import org.junit.Assert.assertEquals
import org.junit.Test

class DescribeSeasonTest {
    @Test
    fun `an aired season gives its year and length`() {
        assertEquals("2024 - 10 episodes", say("2024-02-27", 10))
        assertEquals("2024 - 1 episode", say("2024-02-27", 1))
        assertEquals("2024", say("2024-02-27", 0))
    }

    @Test
    fun `an unaired season gives its date, or says there is none`() {
        assertEquals("Airs 3 Jan 2027", say("2027-01-03", 8, aired = false))
        assertEquals("No date yet", say(null, 0, aired = false))
    }

    private fun say(
        airDate: String?,
        episodes: Int,
        aired: Boolean = true,
    ) = describeSeason(Season(1, "Season 1", airDate, episodes), aired)
}
