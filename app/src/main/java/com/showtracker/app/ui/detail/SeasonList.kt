package com.showtracker.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.showtracker.app.domain.Season
import com.showtracker.app.domain.TrackedShow
import com.showtracker.app.domain.hasAired
import com.showtracker.app.domain.realSeasons
import com.showtracker.app.domain.seasonInProgress
import com.showtracker.app.ui.theme.Accent
import com.showtracker.app.ui.theme.Bg
import com.showtracker.app.ui.theme.Border
import com.showtracker.app.ui.theme.StateAiring
import com.showtracker.app.ui.theme.Surface
import com.showtracker.app.ui.theme.TextFaint
import com.showtracker.app.ui.theme.TextMuted
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** English like the rest of the app, whatever the phone's language. */
private val AirDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/**
 * The seasons, each with a box for watched and a chip for partway through.
 *
 * [onTick] gets the season whose box was tapped; what that does to the others is
 * `watchedAfterTap`. [onInProgress] gets the season to mark, or null to clear it.
 */
@Composable
internal fun SeasonList(
    show: TrackedShow,
    today: LocalDate,
    onTick: (Int) -> Unit,
    onInProgress: (Int?) -> Unit,
) {
    val seasons = realSeasons(show.seasons).sortedBy { it.seasonNumber }
    if (seasons.isEmpty()) return

    val inProgress = seasonInProgress(show, today)?.seasonNumber

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SeasonsHeading(show, seasons.filter { hasAired(it, today) })
        seasons.forEach { season ->
            val number = season.seasonNumber
            SeasonRow(
                season = season,
                look =
                    SeasonLook(
                        aired = hasAired(season, today),
                        watched = number <= show.watchedThroughSeason,
                        inProgress = number == inProgress,
                    ),
                onTick = { onTick(number) },
                onToggleInProgress = { onInProgress(number.takeIf { it != inProgress }) },
            )
        }
    }
}

@Composable
private fun SeasonsHeading(
    show: TrackedShow,
    aired: List<Season>,
) {
    val watched = aired.count { it.seasonNumber <= show.watchedThroughSeason }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            "Seasons",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (aired.isNotEmpty()) {
            Text(
                "$watched of ${aired.size} watched",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
    if (aired.isNotEmpty()) {
        LinearProgressIndicator(
            progress = { watched.toFloat() / aired.size },
            color = Accent,
            trackColor = Border,
            drawStopIndicator = {},
            // The line above says the same in words.
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
    }
    if (aired.size > 1) {
        Text(
            "Ticking a season ticks the earlier ones too.",
            style = MaterialTheme.typography.bodySmall,
            color = TextFaint,
        )
    }
}

private data class SeasonLook(
    val aired: Boolean,
    val watched: Boolean,
    val inProgress: Boolean,
)

@Composable
private fun SeasonRow(
    season: Season,
    look: SeasonLook,
    onTick: () -> Unit,
    onToggleInProgress: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Surface)
            .toggleable(
                value = look.watched,
                enabled = look.aired,
                role = Role.Checkbox,
                onValueChange = { onTick() },
            ).heightIn(min = 64.dp)
            .padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Checkbox(
            checked = look.watched,
            // The whole row is the target.
            onCheckedChange = null,
            enabled = look.aired,
            colors = CheckboxDefaults.colors(checkmarkColor = Bg),
        )
        Column(Modifier.weight(1f)) {
            Text(
                season.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (look.aired) MaterialTheme.colorScheme.onBackground else TextMuted,
            )
            Text(
                describeSeason(season, look.aired),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        // Only for a season that can be underway: not a finished one, nor an unaired one.
        if (look.aired && !look.watched) {
            WatchingChip(season.seasonNumber, look.inProgress, onToggleInProgress)
        }
    }
}

/** The year leads, so the dates line up down the list and can be scanned in one pass. */
internal fun describeSeason(
    season: Season,
    aired: Boolean,
): String {
    val date = season.airDateOrNull
    if (!aired) return date?.let { "Airs ${it.format(AirDate)}" } ?: "No date yet"

    val episodes =
        when (season.episodeCount) {
            0 -> null
            1 -> "1 episode"
            else -> "${season.episodeCount} episodes"
        }
    return listOfNotNull(date?.year?.toString(), episodes).joinToString(" - ")
}

@Composable
private fun WatchingChip(
    season: Int,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onToggle,
        label = {
            Text(
                "Watching",
                modifier = Modifier.semantics { contentDescription = "Watching season $season" },
            )
        },
        leadingIcon =
            if (selected) {
                {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                }
            } else {
                null
            },
        colors =
            FilterChipDefaults.filterChipColors(
                labelColor = TextMuted,
                selectedContainerColor = StateAiring,
                selectedLabelColor = Bg,
                selectedLeadingIconColor = Bg,
            ),
    )
}
