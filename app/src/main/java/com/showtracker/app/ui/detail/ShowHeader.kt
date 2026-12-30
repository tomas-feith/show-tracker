package com.showtracker.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.domain.nextToWatch
import com.showtracker.app.domain.seasonInProgress
import com.showtracker.app.domain.showState
import com.showtracker.app.network.posterUrl
import com.showtracker.app.ui.components.Poster
import com.showtracker.app.ui.components.ScoreTag
import com.showtracker.app.ui.components.StatePill
import com.showtracker.app.ui.components.describeKind
import com.showtracker.app.ui.components.describeShape
import com.showtracker.app.ui.components.stateLabel
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Bg
import com.showtracker.app.ui.theme.SurfaceAlt
import com.showtracker.app.ui.theme.TextMuted
import java.time.LocalDate

/**
 * The poster over a blurred copy of itself, running up behind the bar.
 *
 * The backdrop is the poster rather than TMDB's own backdrop image, which the app does not
 * store: it is already on the phone, so the header costs no request and works offline.
 */
@Composable
internal fun ShowHeader(
    show: TrackedShow,
    today: LocalDate,
    topInset: Dp,
) {
    Box(Modifier.fillMaxWidth()) {
        posterUrl(show.posterPath)?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // Does nothing below Android 12, where the scrim alone keeps text readable.
                modifier = Modifier.matchParentSize().blur(28.dp),
            )
            Box(Modifier.matchParentSize().background(Scrim))
        }
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = topInset, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Poster(show.posterPath, width = 124.dp, height = 186.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    show.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    describeKind(show),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                // Two lines rather than the library's one: with the vote count beside it,
                // the length has no room left next to the poster.
                ScoreTag(show.voteAverage, show.voteCount, withVotes = true)
                describeShape(show)?.let { shape ->
                    Text(
                        shape,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatePill(stateLabel(showState(show, today), show), maxLines = 2)
            }
        }
    }
}

private val Scrim =
    Brush.verticalGradient(
        0f to Bg.copy(alpha = 0.6f),
        0.5f to Bg.copy(alpha = 0.72f),
        1f to Bg,
    )

/**
 * The one thing most likely wanted next: start the next season, or finish the current one.
 * Nothing when the show is caught up.
 */
@Composable
internal fun NextStep(
    show: TrackedShow,
    today: LocalDate,
    onStart: (Int) -> Unit,
    onFinish: (Int) -> Unit,
) {
    val current = seasonInProgress(show, today)?.seasonNumber
    val next = nextToWatch(show, today)?.seasonNumber
    val (text, action) =
        when {
            current != null -> "Mark season $current watched" to { onFinish(current) }
            next != null -> "Start season $next" to { onStart(next) }
            else -> return
        }
    Button(
        onClick = action,
        shape = RoundedCornerShape(14.dp),
        // Dark on the accent: white on it is under the 4.5:1 that text needs.
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
    }
}

/** The synopsis, cut short until tapped so the seasons stay near the top. */
@Composable
internal fun Overview(text: String) {
    if (text.isBlank()) return

    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var cut by rememberSaveable(text) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = cut || expanded) { expanded = !expanded },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
        )
        if (cut || expanded) {
            Text(
                if (expanded) "Show less" else "Read more",
                style = MaterialTheme.typography.labelLarge,
                color = Accent,
            )
        }
    }
}

private const val COLLAPSED_LINES = 4

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenreRow(genres: List<String>) {
    if (genres.isEmpty()) return

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        genres.forEach { genre ->
            Text(
                genre,
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceAlt)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}
