package com.showtracker.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.showtracker.app.domain.LibraryFilters
import com.showtracker.app.domain.LibraryLayout
import com.showtracker.app.domain.LibrarySort
import com.showtracker.app.domain.RuntimeBand
import com.showtracker.app.domain.ScoreFloor
import com.showtracker.app.domain.StateGroup
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Surface
import com.showtracker.app.ui.theme.TextFaint
import com.showtracker.app.ui.theme.TextMuted

/**
 * Layout, order and filters in one sheet.
 *
 * One rather than a menu and a sheet: they answer the same question - what do I want to see
 * - and as separate buttons they crowded the bar. Nothing here waits for a confirm button:
 * the list behind the sheet changes as each chip is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewSheet(
    view: ViewChoices,
    genres: List<String>,
    onLayout: (LibraryLayout) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onFilters: (LibraryFilters) -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Section("Layout") {
                LibraryLayout.entries.forEach { layout ->
                    Chip(layout.label, layout == view.layout) { onLayout(layout) }
                }
            }
            Section("Sort by") {
                LibrarySort.entries.forEach { sort ->
                    Chip(sort.label, sort == view.sort) { onSort(sort) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Filters(view.filters, genres, onFilters)
        }
    }
}

@Composable
private fun Filters(
    filters: LibraryFilters,
    genres: List<String>,
    onChange: (LibraryFilters) -> Unit,
) {
    Row(
        // As tall as the button, so the sheet does not jump when it appears.
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Filter",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (filters.active) {
            TextButton(onClick = { onChange(LibraryFilters()) }) {
                Text("Clear filters", color = Accent)
            }
        }
    }
    Section("Favourites") {
        Chip("Starred only", filters.favouritesOnly) {
            onChange(filters.copy(favouritesOnly = !filters.favouritesOnly))
        }
    }

    Section("State") {
        StateGroup.entries.forEach { group ->
            Chip(group.label, group in filters.states) {
                onChange(filters.copy(states = filters.states.toggle(group)))
            }
        }
    }

    // Absent rather than empty before the first refresh fills the column in: an
    // empty row of chips under a heading reads as a broken screen.
    if (genres.isNotEmpty()) {
        Section("Genre") {
            genres.forEach { genre ->
                Chip(genre, genre in filters.genres) {
                    onChange(filters.copy(genres = filters.genres.toggle(genre)))
                }
            }
        }
    }

    Section("Episode length") {
        RuntimeBand.entries.forEach { band ->
            Chip(band.label, band == filters.runtime) {
                // Tapping the chosen one lets go, the same tap-again-to-undo the
                // season rows use. Without it a single-select row is a trap: there
                // is no other way back to "any length".
                onChange(filters.copy(runtime = band.takeIf { it != filters.runtime }))
            }
        }
    }

    Section("Score") {
        ScoreFloor.entries.forEach { floor ->
            Chip(floor.label, floor == filters.score) {
                onChange(filters.copy(score = floor.takeIf { it != filters.score }))
            }
        }
    }

    Text(
        "Shows TMDB has no length or score for are hidden while those filters are " +
            "on, since there is nothing to judge them against.",
        style = MaterialTheme.typography.bodySmall,
        color = TextFaint,
    )
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Text(
        title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = TextMuted,
    )
    // Wrapped rather than scrolled sideways, so no choice is hidden off the edge.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}
