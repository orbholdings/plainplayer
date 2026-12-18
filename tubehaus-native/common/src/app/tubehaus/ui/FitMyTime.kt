package app.tubehaus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tubehaus.engine.Video

// Shared by public playlists and saved lists, including the 3½-hour commute.
internal val fitTimePresetsMinutes = listOf(5, 10, 15, 20, 30, 60, 90, 120, 180, 210, 240, 360)

internal fun fitTimePresetLabel(minutes: Int): String {
    val hours = minutes / 60
    val remainder = minutes % 60
    return when {
        minutes <= 60 -> tr("{n} min").replace("{n}", minutes.toString())
        remainder == 0 -> tr("{h} hr").replace("{h}", hours.toString())
        else -> tr("{h} hr {m} min").replace("{h}", hours.toString()).replace("{m}", remainder.toString())
    }
}

/** Keep list order, but skip anything that cannot fit or has no predictable runtime. */
internal fun videosThatFit(videos: List<Video>, budgetSeconds: Int): List<Video> {
    var remaining = budgetSeconds
    val seen = hashSetOf<String>()
    return videos.filter { video ->
        if (video.live || video.short || video.lengthSec !in 1..remaining || !seen.add(video.id)) false
        else { remaining -= video.lengthSec; true }
    }
}

@Composable
internal fun FitMyTimeDialog(app: AppState, videos: List<Video>, dismiss: () -> Unit) {
    var minutes by remember { mutableIntStateOf(15) }
    val fit = remember(videos, minutes) { videosThatFit(videos, minutes * 60) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(tr("Fit my time")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
                    fitTimePresetsMinutes.forEach { option ->
                        FilterChip(
                            selected = option == minutes,
                            onClick = { minutes = option },
                            label = { Text(fitTimePresetLabel(option)) },
                        )
                    }
                }
                Text(if (fit.isEmpty()) tr("No videos with a known length fit this time.")
                    else tr("{n} videos").replace("{n}", fit.size.toString()) + " · " + duration(fit.sumOf { it.lengthSec }))
                Text(tr("Uses the videos loaded in this list. Live videos and Shorts are skipped."))
            }
        },
        confirmButton = {
            TextButton(enabled = fit.isNotEmpty(), onClick = {
                val first = fit.firstOrNull() ?: return@TextButton
                dismiss()
                app.watch(first, fit.drop(1), limitedQueue = true)
            }) { Text(tr("Play")) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(tr("Cancel")) } },
    )
}
