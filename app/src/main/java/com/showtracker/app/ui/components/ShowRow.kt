package com.showtracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.domain.showState
import com.showtracker.app.network.posterUrl
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Border
import com.showtracker.app.ui.theme.StateAiring
import com.showtracker.app.ui.theme.Surface
import com.showtracker.app.ui.theme.SurfaceAlt
import com.showtracker.app.ui.theme.TextMuted
import java.time.LocalDate

private val POSTER_WIDTH = 54.dp
private val POSTER_HEIGHT = 81.dp

/**
 * A poster, or a flat placeholder when the show has none.
 *
 * TMDB genuinely returns a null poster path, so the placeholder is a real case rather than
 * a loading state.
 */
@Composable
fun Poster(
    path: String?,
    modifier: Modifier = Modifier,
    width: androidx.compose.ui.unit.Dp = POSTER_WIDTH,
    height: androidx.compose.ui.unit.Dp = POSTER_HEIGHT,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(SurfaceAlt),
    ) {
        val url = posterUrl(path)
        if (url != null) {
            AsyncImage(
                model = url,
                // Decorative: the show's name is already the row's primary label, so a
                // screen reader announcing it twice is noise.
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** A followed show in the library's list layout. */
@Composable
fun ShowRow(
    show: TrackedShow,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface)
            .clickable(onClick = onClick),
    ) {
        // Cleared on an inner node: clearing on the clickable one would take its click
        // action away from TalkBack too.
        Row(
            Modifier
                .clearAndSetSemantics { contentDescription = describeRow(show, today) }
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Poster(show.posterPath, width = 68.dp, height = 102.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                RowTitle(show)
                StatePill(stateLabel(showState(show, today), show))
                if (show.watchedThroughSeason > 0) {
                    Text(
                        text = "Watched through season ${show.watchedThroughSeason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Last, because the state answers "does this need my attention" and the
                // score and length answer "do I want to put it on now". Draws nothing for a
                // show TMDB has given neither for.
                ShowMeta(show)
            }
        }
    }
}

@Composable
private fun RowTitle(show: TrackedShow) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = show.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Without fill = false a short name would push the star to the far edge.
            modifier = Modifier.weight(1f, fill = false),
        )
        if (show.favourite) {
            Icon(
                Icons.Default.Star,
                contentDescription = null,
                tint = Accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * A row for a show that is not (yet) in the library: a search hit, a suggestion, a trending
 * entry.
 *
 * Distinct from [ShowRow], which renders a followed show's progress. Here there is no
 * progress to render - the second line is whatever the calling screen wants to say about
 * why the show is on it - and the trailing tick means "already following" rather than
 * anything about watching.
 */
@Composable
fun ResultRow(
    name: String,
    posterPath: String?,
    subtitle: String,
    tracked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleColor: Color = TextMuted,
    voteAverage: Double = 0.0,
    voteCount: Int = 0,
    /**
     * The row's own side inset.
     *
     * A parameter because the show screen already indents its whole column, and a row
     * carrying a second 16dp there would sit visibly further in than everything above it.
     * Screens that draw these rows edge to edge - search, discovery - take the default.
     */
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(enabled = !tracked, onClick = onClick)
                .padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Poster(posterPath)

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Below the subtitle rather than inside it: the subtitle is the reason this row
            // is on the screen - "Because you follow A, B and 4 others" - and it already
            // runs to two lines. There is no episode count to show beside the score, since
            // a search hit carries nothing but the vote fields.
            ScoreTag(voteAverage, voteCount)
        }

        if (tracked) {
            Icon(
                Icons.Default.Check,
                contentDescription = "Already following",
                tint = StateAiring,
            )
        }
    }
}

/** A one-pixel rule, used between rows and around cards. */
@Composable
fun Divider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Border),
    )
}

/**
 * Row semantics as a screen reader should hear them: one sentence, not four labels.
 *
 * Everything the row draws has to be in here, because [RowSemantics] clears the children's
 * own semantics: anything left out of this string is invisible to a screen reader no matter
 * how plainly it is printed. The score and episode figures were exactly that until this
 * carried them, and the watched-through line before them.
 */
fun describeRow(
    show: TrackedShow,
    today: LocalDate,
): String =
    listOfNotNull(
        show.name,
        "Favourite".takeIf { show.favourite },
        stateLabel(showState(show, today), show).text,
        "Watched through season ${show.watchedThroughSeason}"
            .takeIf { show.watchedThroughSeason > 0 },
        describeMetaAloud(show),
    ).joinToString(". ", postfix = ".")
