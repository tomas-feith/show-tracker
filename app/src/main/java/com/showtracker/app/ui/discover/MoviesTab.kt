package com.showtracker.app.ui.discover

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.showtracker.app.domain.MOVIE_GENRES
import com.showtracker.app.domain.MovieOptions
import com.showtracker.app.domain.describeMovieReason
import com.showtracker.app.domain.formatMovieRuntime
import com.showtracker.app.ui.components.Poster
import com.showtracker.app.ui.components.ResultRow
import com.showtracker.app.ui.components.ScoreTag
import com.showtracker.app.ui.theme.Danger
import com.showtracker.app.ui.theme.Surface
import com.showtracker.app.ui.theme.TextFaint
import com.showtracker.app.ui.theme.TextMuted

/**
 * Films suggested from the shows in the library. Nothing here is tracked: a film can be
 * looked at and hidden, and that is all.
 */
@Composable
fun MoviesTab(viewModel: MoviesViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        OptionsRow(state.options, viewModel::setOptions)

        TabBody(
            data = state.data,
            onDismissError = viewModel::dismissError,
            emptyTitle =
                if (state.options.favouritesOnly) {
                    "No starred shows to go on"
                } else {
                    "Nothing to suggest yet"
                },
            emptyBody =
                if (state.options.favouritesOnly) {
                    "Star a few shows, or turn off \"Starred only\", and films matching " +
                        "what they are about will appear here."
                } else {
                    "Follow a few shows and films sharing their themes will appear here. " +
                        "A narrow genre can also leave nothing to show."
                },
            key = { it.movie.id },
        ) { candidate ->
            val reason = describeMovieReason(candidate)
            ResultRow(
                name = candidate.movie.title,
                posterPath = candidate.movie.posterPath,
                subtitle =
                    listOfNotNull(candidate.movie.releaseDate?.take(YEAR_LENGTH), reason)
                        .joinToString(" - "),
                tracked = false,
                onClick = { viewModel.openPreview(candidate.movie, reason) },
                voteAverage = candidate.movie.voteAverage,
                voteCount = candidate.movie.voteCount,
            )
        }
    }

    preview?.let { showing ->
        MoviePreviewSheet(
            preview = showing,
            onDismissMovie = { viewModel.dismiss(showing.movie.id) },
            onClose = viewModel::closePreview,
        )
    }
}

private const val YEAR_LENGTH = 4

/**
 * The tab's settings, as chips: each one is a single tap and visibly on or off, which a
 * sheet behind a button would hide. Every change reloads the list.
 */
@Composable
private fun OptionsRow(
    options: MovieOptions,
    onChange: (MovieOptions) -> Unit,
) {
    var genresOpen by remember { mutableStateOf(false) }
    val genreName = MOVIE_GENRES.firstOrNull { it.id == options.genreId }?.name

    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            FilterChip(
                selected = genreName != null,
                onClick = { genresOpen = true },
                label = { Text(genreName ?: "Any genre") },
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            )
            DropdownMenu(
                expanded = genresOpen,
                onDismissRequest = { genresOpen = false },
                containerColor = Surface,
            ) {
                DropdownMenuItem(
                    text = { Text("Any genre") },
                    onClick = {
                        genresOpen = false
                        onChange(options.copy(genreId = null))
                    },
                )
                MOVIE_GENRES.forEach { genre ->
                    DropdownMenuItem(
                        text = { Text(genre.name) },
                        onClick = {
                            genresOpen = false
                            onChange(options.copy(genreId = genre.id))
                        },
                    )
                }
            }
        }
        FilterChip(
            selected = options.favouritesOnly,
            onClick = { onChange(options.copy(favouritesOnly = !options.favouritesOnly)) },
            label = { Text("Starred only") },
        )
        FilterChip(
            selected = options.preferRecent,
            onClick = { onChange(options.copy(preferRecent = !options.preferRecent)) },
            label = { Text("Favour recent") },
        )
        FilterChip(
            selected = options.preferHighlyRated,
            onClick = { onChange(options.copy(preferHighlyRated = !options.preferHighlyRated)) },
            label = { Text("Favour highly rated") },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoviePreviewSheet(
    preview: MoviePreview,
    onDismissMovie: () -> Unit,
    onClose: () -> Unit,
) {
    val movie = preview.movie
    val detail = preview.detail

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Poster(movie.posterPath, width = 96.dp, height = 144.dp)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        movie.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        listOfNotNull(
                            (detail?.releaseDate ?: movie.releaseDate)?.take(YEAR_LENGTH),
                            formatMovieRuntime(detail?.runtime),
                        ).joinToString(" - ").ifEmpty { "Date unknown" },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    detail?.genres?.takeIf { it.isNotEmpty() }?.let {
                        Text(
                            it.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                    val (average, votes) =
                        detail?.takeIf { it.voteCount > 0 }?.let { it.voteAverage to it.voteCount }
                            ?: (movie.voteAverage to movie.voteCount)
                    ScoreTag(average, votes, withVotes = true)
                }
            }

            if (preview.reason.isNotEmpty()) {
                Text(preview.reason, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }

            when {
                preview.loading -> {
                    Box(
                        Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }

                preview.error != null -> {
                    Text(preview.error, style = MaterialTheme.typography.bodyMedium, color = Danger)
                }

                else -> {
                    detail?.tagline?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = TextMuted,
                        )
                    }
                    val overview =
                        detail?.overview?.ifBlank { null } ?: movie.overview.ifBlank { null }
                    Text(
                        overview ?: "TMDB has no synopsis for this one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            if (overview ==
                                null
                            ) {
                                TextFaint
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                    )
                }
            }

            OutlinedButton(onClick = onDismissMovie, modifier = Modifier.fillMaxWidth()) {
                Text("Not interested / seen it", color = TextMuted)
            }
            Text(
                "Hides this film from suggestions for good. Settings lists what is hidden if " +
                    "you change your mind.",
                style = MaterialTheme.typography.bodySmall,
                color = TextFaint,
            )
        }
    }
}
