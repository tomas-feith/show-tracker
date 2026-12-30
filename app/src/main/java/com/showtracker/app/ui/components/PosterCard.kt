package com.showtracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.showtracker.app.domain.SearchResult
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.domain.showState
import com.showtracker.app.network.posterUrl
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Bg
import com.showtracker.app.ui.theme.StateAiring
import com.showtracker.app.ui.theme.SurfaceAlt
import com.showtracker.app.ui.theme.TextMuted
import java.time.LocalDate

/** A followed show as a poster, for the library's poster layout. */
@Composable
fun ShowPosterCard(
    show: TrackedShow,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stateLabel(showState(show, today), show)
    PosterCard(
        art = PosterArt(show.name, show.posterPath),
        caption = label.short,
        captionColor = label.color,
        spoken = describeRow(show, today),
        badge = PosterBadge(Icons.Default.Star, Accent).takeIf { show.favourite },
        onClick = onClick,
        modifier = modifier,
    )
}

/** A show that may not be followed yet. One that is wears a tick and does nothing. */
@Composable
fun ResultPosterCard(
    result: SearchResult,
    tracked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val year = result.firstAirDate?.take(YEAR_LENGTH) ?: "Date unknown"
    val scored = result.voteCount > 0
    val score = formatScore(result.voteAverage)
    PosterCard(
        art = PosterArt(result.name, result.posterPath),
        caption = if (scored) "$year - $score" else year,
        captionColor = TextMuted,
        spoken =
            listOfNotNull(
                result.name,
                year,
                "Rated $score out of 10".takeIf { scored },
                "Already following".takeIf { tracked },
            ).joinToString(". ", postfix = "."),
        badge = PosterBadge(Icons.Default.Check, StateAiring).takeIf { tracked },
        onClick = onClick.takeUnless { tracked },
        modifier = modifier,
    )
}

private const val YEAR_LENGTH = 4

private data class PosterArt(
    val name: String,
    val path: String?,
)

private data class PosterBadge(
    val icon: ImageVector,
    val color: Color,
)

@Composable
private fun PosterCard(
    art: PosterArt,
    caption: String,
    captionColor: Color,
    spoken: String,
    badge: PosterBadge?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = onClick != null) { onClick?.invoke() },
    ) {
        // Cleared on an inner node: clearing on the clickable one would take its click
        // action away from TalkBack too.
        Column(
            Modifier.clearAndSetSemantics { contentDescription = spoken },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(POSTER_RATIO)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceAlt),
            ) {
                Artwork(art)
                badge?.let { Badge(it, Modifier.align(Alignment.TopEnd)) }
            }
            Text(
                art.name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 6.dp),
            )
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = captionColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun Artwork(art: PosterArt) {
    val url = posterUrl(art.path)
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        // TMDB has no artwork for some shows, and a blank tile would look broken.
        Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            Text(
                art.name,
                style = MaterialTheme.typography.labelLarge,
                color = TextMuted,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Badge(
    badge: PosterBadge,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .padding(6.dp)
            .size(24.dp)
            .background(Bg.copy(alpha = 0.8f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            badge.icon,
            contentDescription = null,
            tint = badge.color,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** TMDB posters are 2:3. */
const val POSTER_RATIO = 2f / 3f
