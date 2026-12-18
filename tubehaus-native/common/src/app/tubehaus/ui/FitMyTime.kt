package app.tubehaus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.tubehaus.engine.Video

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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (options in listOf(listOf(5, 10, 15), listOf(20, 30, 60))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        options.forEach { option ->
                            FilterChip(selected = option == minutes, onClick = { minutes = option },
                                label = { Text(tr("{n} min").replace("{n}", option.toString())) })
                        }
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
