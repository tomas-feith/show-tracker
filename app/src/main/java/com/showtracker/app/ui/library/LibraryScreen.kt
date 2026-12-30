package com.showtracker.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.showtracker.app.domain.LibraryFilters
import com.showtracker.app.domain.applyFilters
import com.showtracker.app.domain.filterLibrary
import com.showtracker.app.domain.libraryGenres
import com.showtracker.app.domain.sectionLibrary
import com.showtracker.app.domain.sortLibrary
import com.showtracker.app.ui.LibraryViewModel
import com.showtracker.app.ui.icons.Tune
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Bg
import com.showtracker.app.ui.theme.Danger
import com.showtracker.app.ui.theme.TextFaint
import com.showtracker.app.ui.theme.TextMuted
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenShow: (Int) -> Unit,
    onAddShow: () -> Unit,
    onOpenSettings: () -> Unit,
    today: LocalDate = LocalDate.now(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val filters by viewModel.filters.collectAsStateWithLifecycle()

    // Kept in the screen rather than the view model: it is a way of looking at the library,
    // not part of it, and it should not survive being navigated away from and back to.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var choosingView by rememberSaveable { mutableStateOf(false) }

    // Narrowed before sorting, so the order of what survives is the order it would have had
    // in the full library. The search box runs inside the filters rather than beside them:
    // it answers "where is this show", which is a question about what is on screen now.
    // Remembered, because typing recomposes on each keystroke and every pass here walks
    // every season list.
    val filtered =
        remember(state.shows, filters, today) { applyFilters(state.shows, filters, today) }
    val visible = remember(filtered, query) { filterLibrary(filtered, query) }
    val sections =
        remember(visible, state.sort, today) {
            sectionLibrary(sortLibrary(visible, today, state.sort), state.sort, today)
        }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LibraryTopBar(
                hasShows = state.shows.isNotEmpty(),
                searching = searching,
                filtersActive = filters.active,
                onSearchingChange = { open ->
                    searching = open
                    // Closing clears, so the library is never left silently filtered
                    // behind a hidden box.
                    if (!open) query = ""
                },
                onChooseView = { choosingView = true },
            )
        },
        floatingActionButton = {
            if (state.apiKey != null) {
                ExtendedFloatingActionButton(
                    onClick = onAddShow,
                    containerColor = Accent,
                    contentColor = Bg,
                    // The button hides its own text from screen readers.
                    icon = { Icon(Icons.Default.Add, contentDescription = "Add a show") },
                    text = { Text("Add show") },
                )
            }
        },
    ) { insets ->
        Column(Modifier.padding(insets).fillMaxSize()) {
            if (searching) {
                SearchField(query, onQueryChange = { query = it })
            }

            // The disclosure. A filtered library that does not say it is filtered is a
            // library with shows missing from it, and the way back has to be one tap from
            // wherever the surprise happens.
            if (filters.active) {
                FilterSummary(
                    // Before the search box, which the line does not mention and its
                    // button does not clear: counting it would promise a number that
                    // tapping "Clear filters" does not restore.
                    showing = filtered.size,
                    total = state.shows.size,
                    onClear = { viewModel.setFilters(LibraryFilters()) },
                )
            }

            error?.let { message ->
                ErrorLine(message, onDismiss = viewModel::dismissError)
            }

            if (sections.isEmpty()) {
                LibraryPlaceholder(
                    ready = state.ready,
                    hasKey = state.apiKey != null,
                    query = query,
                    filtersActive = filters.active,
                    onOpenSettings = onOpenSettings,
                )
            } else {
                Refreshable(
                    enabled = state.apiKey != null,
                    refreshing = refreshing,
                    onRefresh = { viewModel.refresh() },
                ) {
                    LibraryContent(sections, state.layout, today, onOpenShow)
                }
            }
        }
    }

    if (choosingView) {
        ViewSheet(
            view = ViewChoices(state.layout, state.sort, filters),
            // Union with what is already selected: unfollowing the last comedy show while
            // filtering by Comedy would otherwise remove the only control that could
            // untoggle it, leaving an empty list and no way back but "Clear filters".
            genres = (libraryGenres(state.shows) + filters.genres).distinct().sorted(),
            onLayout = viewModel::setLayout,
            onSort = viewModel::setSort,
            onFilters = viewModel::setFilters,
            onClose = { choosingView = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryTopBar(
    hasShows: Boolean,
    searching: Boolean,
    filtersActive: Boolean,
    onSearchingChange: (Boolean) -> Unit,
    onChooseView: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                "My Shows",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Bg,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        actions = {
            if (hasShows) {
                IconButton(onClick = { onSearchingChange(!searching) }) {
                    Icon(
                        if (searching) Icons.Default.Close else Icons.Default.Search,
                        contentDescription =
                            if (searching) "Close search" else "Search your shows",
                        tint = TextMuted,
                    )
                }
                IconButton(onClick = onChooseView) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = "Layout, sort and filter",
                        // Lit while anything is hidden, so the one control that can empty
                        // the screen says so from the bar itself.
                        tint = if (filtersActive) Accent else TextMuted,
                    )
                }
            }
        },
    )
}

/** Pull to refresh, offered only with a key: without one there is nothing to ask TMDB. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Refreshable(
    enabled: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (enabled) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) { content() }
    } else {
        content()
    }
}

/**
 * What stands in for the list when there is nothing to draw.
 *
 * Four different nothings, and telling them apart is the whole job: a library that has not
 * loaded, one with no key, one narrowed to nothing by a search or a filter, and one that is
 * genuinely empty. Before the filters existed the last case could be assumed, and a user
 * with thirty shows who picked "9.0+" was told to go and find a show.
 */
@Composable
private fun LibraryPlaceholder(
    ready: Boolean,
    hasKey: Boolean,
    query: String,
    filtersActive: Boolean,
    onOpenSettings: () -> Unit,
) {
    when {
        // Deliberately blank until the first database and settings emission arrives. A
        // flash of "no TMDB key yet" before the real state lands reads as data loss.
        !ready -> {
            Unit
        }

        !hasKey -> {
            Empty(
                title = "No TMDB key yet",
                body = "Paste a TMDB key in Settings to start following shows.",
                action = { Button(onClick = onOpenSettings) { Text("Open Settings") } },
            )
        }

        query.isNotBlank() -> {
            Empty(
                title = "No shows match",
                body =
                    if (filtersActive) {
                        // Otherwise the app asserts the show is not in the library, when it
                        // may be sitting there behind a filter.
                        "Nothing called \"${query.trim()}\" matches your filters."
                    } else {
                        "Nothing in your library is called \"${query.trim()}\"."
                    },
            )
        }

        filtersActive -> {
            Empty(
                title = "No shows match these filters",
                body = "Clear them, or widen them, to see your library again.",
            )
        }

        else -> {
            Empty(
                title = "Nothing followed yet",
                body = "Tap \"Add show\" to find one.",
            )
        }
    }
}

/**
 * The disclosure line, shown only while something is hidden.
 *
 * A filtered library that does not say it is filtered is a library with shows missing from
 * it, so the count and the way back are on screen together, above the list rather than
 * buried in the sheet that set them.
 */
@Composable
private fun FilterSummary(
    showing: Int,
    total: Int,
    onClear: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Showing $showing of $total",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        TextButton(onClick = onClear) { Text("Clear filters", color = Accent) }
    }
}

/** The refresh failure, tappable to dismiss. */
@Composable
private fun ErrorLine(
    message: String,
    onDismiss: () -> Unit,
) {
    Text(
        text = message,
        color = Danger,
        style = MaterialTheme.typography.bodySmall,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onDismiss)
                .padding(16.dp),
    )
}

/**
 * The filter box, focused as it appears so the keyboard is already up.
 *
 * Below the bar rather than replacing the title in it: it matches the box on the add-a-show
 * screen, which is the other place in the app someone types a show's name.
 */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Search your shows", color = TextFaint) },
        singleLine = true,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focus),
    )
}

@Composable
private fun Empty(
    title: String,
    body: String,
    action: @Composable () -> Unit = {},
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = TextFaint,
                textAlign = TextAlign.Center,
            )
            action()
        }
    }
}
