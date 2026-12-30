package com.showtracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.showtracker.app.domain.Direction
import com.showtracker.app.domain.ShowState
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.domain.describeDays
import com.showtracker.app.domain.formatEpisode
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.StateAiring
import com.showtracker.app.ui.theme.StateNew
import com.showtracker.app.ui.theme.TextMuted

/**
 * A show's state in words. [short] is for a poster's caption, which has room for about
 * fifteen characters before it is cut.
 */
internal data class StateLabel(
    val text: String,
    val short: String,
    val color: Color,
)

internal fun stateLabel(
    state: ShowState,
    show: TrackedShow,
): StateLabel =
    when (state) {
        is ShowState.Watching -> {
            val season = state.season.seasonNumber
            val waiting = state.seasonsWaiting
            StateLabel(
                text =
                    if (waiting == 0) {
                        "Watching season $season"
                    } else {
                        "Watching season $season - $waiting more waiting"
                    },
                short = "Watching S$season",
                color = StateAiring,
            )
        }

        is ShowState.Behind -> {
            behindLabel(state)
        }

        is ShowState.Airing -> {
            val text =
                "${formatEpisode(state.next)} ${describeDays(state.daysUntil, Direction.UNTIL)}"
            StateLabel(text, text, StateAiring)
        }

        is ShowState.Running -> {
            val season = state.season.seasonNumber
            StateLabel(
                text =
                    if (state.episodesAired in 1 until state.episodeCount) {
                        "Season $season airing - " +
                            "${state.episodesAired} of ${state.episodeCount} out"
                    } else {
                        "Season $season airing"
                    },
                short = "S$season airing",
                color = StateAiring,
            )
        }

        is ShowState.Upcoming -> {
            val season = state.season.seasonNumber
            val days = describeDays(state.daysUntil, Direction.UNTIL)
            StateLabel("Season $season $days", "S$season $days", Accent)
        }

        ShowState.Waiting -> {
            StateLabel("No date yet", "No date yet", TextMuted)
        }

        ShowState.Ended -> {
            val text = if (show.status == "Canceled") "Canceled" else "Ended"
            StateLabel(text, text, TextMuted)
        }
    }

private fun behindLabel(state: ShowState.Behind): StateLabel {
    val season = state.latest.seasonNumber
    val behind = state.seasonsBehind
    return if (behind == 1) {
        val ago = describeDays(state.daysAgo, Direction.AGO)
        StateLabel("Season $season out $ago", "S$season is out", StateNew)
    } else {
        StateLabel("$behind seasons behind", "$behind behind", StateNew)
    }
}

/** The state as a tinted pill, so it is the first thing read after the title. */
@Composable
internal fun StatePill(
    label: StateLabel,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    Text(
        text = label.text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = label.color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .clip(RoundedCornerShape(8.dp))
                .background(label.color.copy(alpha = PILL_TINT))
                .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

private const val PILL_TINT = 0.14f
