package com.showtracker.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.showtracker.app.domain.LibraryLayout
import com.showtracker.app.domain.LibrarySection
import com.showtracker.app.ui.components.ShowPosterCard
import com.showtracker.app.ui.components.ShowRow
import com.showtracker.app.ui.theme.TextMuted
import java.time.LocalDate

/** Room under the last show, so the add button never covers it. */
private val Padding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 96.dp)

/** Three across on an ordinary phone, more on anything wider. */
private val POSTER_MIN_WIDTH = 100.dp

@Composable
internal fun LibraryContent(
    sections: List<LibrarySection>,
    layout: LibraryLayout,
    today: LocalDate,
    onOpenShow: (Int) -> Unit,
) {
    when (layout) {
        LibraryLayout.LIST -> ShowList(sections, today, onOpenShow)
        LibraryLayout.POSTERS -> PosterGrid(sections, today, onOpenShow)
    }
}

@Composable
private fun ShowList(
    sections: List<LibrarySection>,
    today: LocalDate,
    onOpenShow: (Int) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = Padding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sections.forEach { section ->
            section.group?.let { group ->
                item(key = group.name, contentType = "heading") {
                    SectionHeading(group.label, section.shows.size)
                }
            }
            items(section.shows, key = { it.id }, contentType = { "show" }) { show ->
                ShowRow(show, today, onClick = { onOpenShow(show.id) })
            }
        }
    }
}

@Composable
private fun PosterGrid(
    sections: List<LibrarySection>,
    today: LocalDate,
    onOpenShow: (Int) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(POSTER_MIN_WIDTH),
        modifier = Modifier.fillMaxSize(),
        contentPadding = Padding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        sections.forEach { section ->
            section.group?.let { group ->
                item(
                    key = group.name,
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "heading",
                ) { SectionHeading(group.label, section.shows.size) }
            }
            items(section.shows, key = { it.id }, contentType = { "show" }) { show ->
                ShowPosterCard(show, today, onClick = { onOpenShow(show.id) })
            }
        }
    }
}

@Composable
private fun SectionHeading(
    title: String,
    count: Int,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 2.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text("$count", style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    }
}
