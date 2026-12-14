package com.showtracker.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.showtracker.app.ui.LibraryViewModel
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.TextFaint
import com.showtracker.app.ui.theme.TextMuted

/** How many to list before collapsing behind "show all". */
private const val COLLAPSED = 5

/**
 * The shows hidden from suggestions, and the way back.
 *
 * "Not interested" is otherwise a one-way door: it is a single tap, it is permanent, and
 * until this existed there was no screen anywhere that would even tell you what you had
 * hidden. A destructive action reachable by mis-tap needs somewhere to undo it, and that
 * is worth more than the handful of rows it costs.
 */
@Composable
fun DismissedSection(viewModel: LibraryViewModel) {
    val shows by viewModel.dismissedShows.collectAsState(initial = emptyList())
    val movies by viewModel.dismissedMovies.collectAsState(initial = emptyList())
    val ratings by viewModel.movieRatings.collectAsState(initial = emptyList())

    HiddenList(
        title = "Hidden from suggestions",
        caption = "These never appear in \"For you\". They are still findable through search.",
        // A dismissal made before names were stored has none; the id is at least something
        // to identify the row by, rather than a blank line with a button.
        entries =
            shows.map {
                HiddenEntry(
                    it.id,
                    it.name.ifBlank { "Show #${it.id}" },
                    it.name.isBlank(),
                )
            },
        onRestore = viewModel::restoreDismissed,
        onRestoreAll = viewModel::restoreAllDismissed,
    )

    HiddenList(
        title = "Movies hidden from suggestions",
        caption = "Films marked \"Not interested / seen it\" on the Movies tab.",
        entries =
            movies.map {
                HiddenEntry(it.id, it.title.ifBlank { "Movie #${it.id}" }, it.title.isBlank())
            },
        onRestore = viewModel::restoreDismissedMovie,
        onRestoreAll = viewModel::restoreAllDismissedMovies,
    )

    HiddenList(
        title = "Your film ratings",
        caption =
            "Thumbs from the Movies tab, which shape its suggestions. Forgetting a dislike " +
                "also lets the film be suggested again.",
        entries =
            ratings.map { rating ->
                val verdict = if (rating.liked) "Liked" else "Disliked"
                HiddenEntry(rating.id, "$verdict: ${rating.title}", unnamed = false)
            },
        onRestore = viewModel::forgetMovieRating,
        onRestoreAll = viewModel::forgetAllMovieRatings,
        actionLabel = "Forget",
        allLabel = "Forget all ratings",
    )
}

/** One row of a hidden list. [unnamed] rows are drawn faint: the label is only an id. */
private data class HiddenEntry(
    val id: Int,
    val label: String,
    val unnamed: Boolean,
)

/** Shows and films are hidden separately - their TMDB ids overlap - but listed alike. */
@Composable
private fun HiddenList(
    title: String,
    caption: String,
    entries: List<HiddenEntry>,
    onRestore: (Int) -> Unit,
    onRestoreAll: () -> Unit,
    actionLabel: String = "Un-hide",
    allLabel: String = "Un-hide all",
) {
    var expanded by remember { mutableStateOf(false) }

    if (entries.isEmpty()) return

    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
        caption,
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
    )

    val shown = if (expanded) entries else entries.take(COLLAPSED)
    shown.forEach { entry ->
        HiddenRow(entry, actionLabel) { onRestore(entry.id) }
    }

    if (entries.size > COLLAPSED) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(
                if (expanded) "Show fewer" else "Show all ${entries.size}",
                color = Accent,
            )
        }
    }

    OutlinedButton(
        onClick = onRestoreAll,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(allLabel, color = TextMuted)
    }
}

@Composable
private fun HiddenRow(
    entry: HiddenEntry,
    actionLabel: String,
    onRestore: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            entry.label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (entry.unnamed) TextFaint else MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRestore) {
            Text(actionLabel, color = Accent)
        }
    }
}
