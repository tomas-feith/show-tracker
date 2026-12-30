package com.showtracker.app.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration.Long
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.showtracker.app.domain.SearchResult
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.domain.seasonsChanged
import com.showtracker.app.domain.watchedAfterTap
import com.showtracker.app.ui.LibraryViewModel
import com.showtracker.app.ui.components.Preview
import com.showtracker.app.ui.components.PreviewSheet
import com.showtracker.app.ui.components.ResultPosterCard
import com.showtracker.app.ui.icons.StarBorder
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Danger
import com.showtracker.app.ui.theme.Surface
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun DetailScreen(
    showId: Int,
    viewModel: LibraryViewModel,
    detailViewModel: ShowDetailViewModel,
    onBack: () -> Unit,
    today: LocalDate = LocalDate.now(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val show = state.shows.firstOrNull { it.id == showId }
    val similar by detailViewModel.similar.collectAsStateWithLifecycle()
    val preview by detailViewModel.preview.collectAsStateWithLifecycle()
    val tracked = state.shows.map { it.id }.toSet()
    var confirmingRemove by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Keyed on the key as well as the show: opening a show before a TMDB key has been saved
    // should fill the section in once there is one, not leave it empty until a relaunch.
    LaunchedEffect(showId, state.apiKey) {
        if (state.apiKey != null) detailViewModel.load(showId)
    }

    // One mark moves several seasons at once, so a slip can cost more than the one tapped.
    fun moveMark(
        current: TrackedShow,
        season: Int,
    ) {
        val before = current.watchedThroughSeason
        viewModel.setWatchedThrough(showId, season)
        snackbar.currentSnackbarData?.dismiss()
        val changed = seasonsChanged(current, before, season, today)
        if (changed < 2) return

        val what = if (season > before) "marked watched" else "marked unwatched"
        scope.launch {
            val result =
                snackbar.showSnackbar("$changed seasons $what", "Undo", duration = Long)
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreProgress(showId, before, current.inProgressSeason)
            }
        }
    }

    // Closes the undo first: it restores this marker too, so left open it would put the old
    // one back over the choice being made here.
    fun markInProgress(season: Int?) {
        snackbar.currentSnackbarData?.dismiss()
        viewModel.setInProgress(showId, season)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            DetailTopBar(
                show = show,
                scroll = scroll,
                onBack = onBack,
                onFavourite = { viewModel.setFavourite(showId, it) },
                onRemove = { confirmingRemove = true },
            )
        },
    ) { insets ->
        // Gone the moment it is removed, while the screen is still on its way out.
        if (show == null) return@Scaffold

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(bottom = insets.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ShowHeader(show, today, topInset = insets.calculateTopPadding() + 8.dp)
            Column(
                Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                NextStep(
                    show = show,
                    today = today,
                    onStart = { markInProgress(it) },
                    onFinish = { moveMark(show, it) },
                )
                Overview(show.overview)
                GenreRow(show.genres)
                SeasonList(
                    show = show,
                    today = today,
                    onTick = { moveMark(show, watchedAfterTap(show.watchedThroughSeason, it)) },
                    onInProgress = { markInProgress(it) },
                )
            }
            SimilarSection(
                similar = similar,
                tracked = tracked,
                onOpen = detailViewModel::openPreview,
                onDismissError = detailViewModel::dismissError,
            )
        }
    }

    preview?.let { showing ->
        SuggestionSheet(showing, tracked, viewModel, detailViewModel)
    }

    if (confirmingRemove && show != null) {
        ConfirmRemoval(
            name = show.name,
            onConfirm = {
                confirmingRemove = false
                viewModel.removeShow(show.id)
                onBack()
            },
            onCancel = { confirmingRemove = false },
        )
    }
}

/**
 * Clear over the artwork until the page moves, since the poster would otherwise slide under
 * the buttons and hide them. The name joins once the one in the header has gone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopBar(
    show: TrackedShow?,
    scroll: ScrollState,
    onBack: () -> Unit,
    onFavourite: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val headerEnd = with(LocalDensity.current) { HEADER_SCROLL.toPx() }
    val past by remember(scroll, headerEnd) { derivedStateOf { scroll.value > headerEnd } }
    val moved by remember(scroll) { derivedStateOf { scroll.value > 0 } }
    val background by animateColorAsState(if (moved) Surface else Color.Transparent, label = "bar")

    TopAppBar(
        title = {
            if (past) {
                Text(show?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = {
            if (show != null) {
                FavouriteToggle(show.favourite, show.name, onFavourite)
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "Stop following")
                }
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                actionIconContentColor = MaterialTheme.colorScheme.onBackground,
            ),
    )
}

/** How far the page scrolls before the name in the header has left the screen. */
private val HEADER_SCROLL = 150.dp

/**
 * The one destructive action on this screen, behind a confirmation.
 *
 * Worth confirming because it is the only thing here that loses data the app cannot get
 * back: the seasons come from TMDB, the watched-through position does not.
 */
@Composable
private fun ConfirmRemoval(
    name: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Stop following $name?") },
        text = { Text("Your watched-through position for this show is forgotten.") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Stop following", color = Danger) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
    )
}

@Composable
private fun FavouriteToggle(
    favourite: Boolean,
    name: String,
    onToggle: (Boolean) -> Unit,
) {
    IconButton(onClick = { onToggle(!favourite) }) {
        Icon(
            if (favourite) Icons.Default.Star else Icons.Default.StarBorder,
            contentDescription =
                if (favourite) {
                    "Remove $name from favourites"
                } else {
                    "Add $name to favourites"
                },
            tint = if (favourite) Accent else MaterialTheme.colorScheme.onBackground,
        )
    }
}

/**
 * The same preview sheet the discovery screen uses, on the same terms.
 *
 * Following from here is the point of the section, and "Not interested" is offered because
 * these rows are suggestions: a show turned down here is turned down everywhere, which is
 * what the button already promised on the other screen.
 */
@Composable
private fun SuggestionSheet(
    showing: Preview,
    tracked: Set<Int>,
    viewModel: LibraryViewModel,
    detailViewModel: ShowDetailViewModel,
) {
    PreviewSheet(
        preview = showing,
        alreadyFollowing = showing.id in tracked,
        onFollow = { seenUpTo ->
            viewModel.addShow(showing.id, seenUpTo, detailViewModel::showError)
            detailViewModel.onFollowed(showing.id)
            detailViewModel.closePreview()
        },
        onDismissShow = { detailViewModel.dismiss(showing.id) },
        onClose = detailViewModel::closePreview,
    )
}

/**
 * "More like this", at the foot of the show.
 *
 * TMDB's list for this one show, in TMDB's order. The discovery screen ranks its pool by
 * agreement between several of the user's shows, and with a single seed there is no
 * agreement to measure - so re-ordering here would only replace TMDB's own confidence with
 * a tiebreak that means nothing.
 *
 * A followed show stays in the list wearing the "already following" tick rather than being
 * dropped. The discovery tab drops them because it answers "what next", and something you
 * already have is not an answer to that; this section answers "what is this show like", and
 * being shown three you already follow is part of the answer.
 *
 * Nothing is drawn until there is something to draw: a failed fetch is one dismissable
 * line, and an empty one is silence rather than a heading over a gap.
 */
@Composable
private fun SimilarSection(
    similar: SimilarShows,
    tracked: Set<Int>,
    onOpen: (SearchResult) -> Unit,
    onDismissError: () -> Unit,
) {
    if (similar.loading) {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        return
    }

    similar.error?.let { message ->
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = Danger,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismissError)
                    .padding(16.dp),
        )
        return
    }

    if (similar.items.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "More like this",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(similar.items, key = { it.id }) { result ->
                ResultPosterCard(
                    result = result,
                    tracked = result.id in tracked,
                    onClick = { onOpen(result) },
                    modifier = Modifier.width(120.dp),
                )
            }
        }
    }
}
