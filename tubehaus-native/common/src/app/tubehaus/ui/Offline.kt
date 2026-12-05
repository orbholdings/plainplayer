package app.tubehaus.ui

import app.tubehaus.data.SongMeta
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tubehaus.data.JsonFile
import app.tubehaus.engine.Caption
import app.tubehaus.engine.Format
import app.tubehaus.engine.Sys
import app.tubehaus.engine.Net
import app.tubehaus.engine.ServerVideo
import app.tubehaus.engine.Stream
import app.tubehaus.engine.Video
import app.tubehaus.engine.YouTube
import app.tubehaus.engine.oneDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** One downloaded file: the format it came from (with its index ranges) and where it lies. */
@Serializable
data class SavedFile(
    val itag: Int,
    val mime: String,
    val codecs: String,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrate: Int = 0,
    val size: Long = 0,
    val init: List<Long>? = null,
    val index: List<Long>? = null,
    val sampleRate: Int = 0,
    val channels: Int = 2,
    /** relative to the offline folder */
    val file: String,
)

/** captions saved with a video, cleaned WebVTT ([file] relative to the offline folder) */
@Serializable
data class SavedCaption(val lang: String, val name: String, val file: String)

@Serializable
data class SavedVideo(
    val id: String,
    val title: String,
    val author: String = "",
    val channelId: String = "",
    val lengthSec: Int = 0,
    val video: SavedFile,
    val audio: SavedFile,
    val at: Long = 0,
    /** the audio track's name when it isn't the original (a dub, audio description) */
    val audioName: String = "",
    val caption: SavedCaption? = null,
    val watchAudio: Boolean = false,
) {
    val size: Long get() = if (video.file == audio.file) video.size else video.size + audio.size
    fun asVideo() = Video(id, title, author, channelId, lengthSec)
}

@Serializable
data class OfflineIndex(val items: Map<String, SavedVideo> = emptyMap())

/** "123 MB", "1.4 GB" */
fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> oneDecimal(bytes / (1024.0 * 1024 * 1024)) + " GB"
    else -> "${(bytes shr 20).coerceAtLeast(1)} MB"
}

/** a video's audio tracks to pick from: (track id, name), the original first; empty when it has one */
fun audioChoices(audio: List<Format>): List<Pair<String, String>> {
    val out = audio.filter { !it.drc && it.audioTrack != null }.distinctBy { it.audioTrack }.sortedBy { if (it.audioDefault) 0 else 1 }
        .map { f -> f.audioTrack!! to (f.audioTrackName ?: f.audioLang?.let { Sys.languageName(it, L.lang) } ?: f.audioTrack) }
    return if (out.size > 1) out else emptyList()
}

/** a label with the choice beside it; the choice opens a list */
@Composable
private fun Choice(label: String, now: String, options: List<String>, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { open = true }) { Text(now, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            DropdownMenu(open, onDismissRequest = { open = false }) {
                options.forEachIndexed { i, o -> DropdownMenuItem(text = { Text(o) }, onClick = { open = false; pick(i) }) }
            }
        }
    }
}

/**
 * Which quality to save (asked once per download, the last choice is remembered), and where the
 * device can: the audio track (original, a dub, audio description) and captions to keep with it.
 */
@Composable
fun OfflineDialog(app: AppState, v: Video) {
    val all = listOf(2160, 1440, 1080, 720, 480, 360)
    var quality by remember(v.id) { mutableStateOf(app.store.settings.value.offlineHeight.takeIf { it in all } ?: 720) }
    var picked by remember(v.id) { mutableStateOf(false) }
    var audioOnly by remember(v.id) { mutableStateOf(false) }
    var best by remember(v.id) { mutableStateOf(0) }
    val heights = if (best <= 0) all else all.filter { it <= best }.ifEmpty { listOf(all.last()) }
    val height = quality.takeIf { it in heights } ?: heights.first()
    var tracks by remember(v.id) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var caps by remember(v.id) { mutableStateOf<List<Caption>>(emptyList()) }
    val playing = app.playback.stream?.takeIf { it.id == v.id && it.client != "offline" && it.audio.isNotEmpty() }
    LaunchedEffect(v.id) {
        val stream = playing ?: runCatching { YouTube.stream(v.id) }.getOrNull()
        if (stream != null) {
            best = stream.video.maxOfOrNull { f -> if (f.width > 0 && f.height > 0) minOf(f.width, f.height) else f.height } ?: 0
            if (app.offline.pickTracks) { tracks = audioChoices(stream.audio); caps = stream.captions }
        }
    }
    var track by remember(v.id) { mutableStateOf(0) }
    var cap by remember(v.id) { mutableStateOf<Caption?>(null) }
    var server by remember(v.id) { mutableStateOf(false) }
    val onServer = !audioOnly && ServerVideo.on && server
    AlertDialog(
        onDismissRequest = { app.offline.asking = null },
        title = { Text(tr("Download")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(v.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !audioOnly, onClick = { audioOnly = false }, label = { Text(tr("Video")) })
                    FilterChip(selected = audioOnly, onClick = { audioOnly = true }, label = { Text(tr("Audio only")) })
                }
                if (audioOnly) {
                    Text(tr("Saves only the sound, not the picture."), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                } else {
                    Choice(tr("Video quality"), "${height}p", heights.map { "${it}p" }) { quality = heights[it]; picked = true }
                    if (ServerVideo.on) Row(
                        Modifier.fillMaxWidth().clickable { server = !server }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(server, onCheckedChange = { server = it })
                        Column {
                            Text(tr("Keep on the server instead"))
                            Text(tr("Every device then plays it from the server"), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (!onServer && tracks.isNotEmpty()) Choice(tr("Audio track"), tracks.getOrNull(track)?.second ?: "", tracks.map { it.second }) { track = it }
                if (!onServer && !audioOnly && caps.isNotEmpty()) Choice(tr("Captions"), cap?.name ?: tr("Off"), listOf(tr("Off")) + caps.map { it.name }) { cap = caps.getOrNull(it - 1) }
                if (!onServer) Text(tr("Saved under Video library → Downloads."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                Text(tr("Only download content you have permission to save."), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (picked && !audioOnly) app.store.settings.update { it.copy(offlineHeight = height) }
                val audioTrack = tracks.getOrNull(track)?.takeIf { track > 0 }?.first
                app.offline.asking = null
                if (audioOnly) app.offline.start(v, 0, track = audioTrack, audioOnly = true, watchAudio = true)
                else if (onServer) app.scope.launch {
                    app.toast(tr("Keeping it on the server..."))
                    try {
                        ServerVideo.keep(v, height)
                        app.toast(tr("Kept on the server"))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        app.toast(tr(e.message ?: "The server couldn't save it"))
                    }
                } else app.offline.start(v, height, audioTrack, cap)
            }) { Text(tr(if (audioOnly) "Download audio" else "Download video")) }
        },
        dismissButton = { TextButton(onClick = { app.offline.asking = null }) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun DownloadFolder(app: AppState) {
    val scope = rememberCoroutineScope()
    var folder by remember { mutableStateOf(app.offline.folder) }
    var note by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr("Download folder"), style = MaterialTheme.typography.titleSmall)
            Text(folder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (app.platform.canPickFolder) TextButton(onClick = { app.platform.openFolder(folder) }) { Text(tr("Open")) }
        TextButton(onClick = {
            app.platform.pickFolder(folder) { picked ->
                if (picked != null) scope.launch {
                    note = tr("Moving...")
                    val ok = app.offline.moveTo(picked)
                    folder = app.offline.folder
                    note = if (ok) "" else if (app.offline.progress.isNotEmpty()) tr("Wait until the downloads finish, then try again.")
                        else tr("TubeHaus can't write to that folder.")
                }
            }
        }) { Text(tr("Change")) }
    }
}

/**
 * The songs saved in the music tab, which its library shows rather than Downloads. Those saved before the
 * list was kept (2.2.0: the sound alone, no picture) are put into it once.
 */
@Composable
fun savedSongIds(app: AppState): Set<String> {
    val md by app.store.music.state.collectAsState()
    val saved by app.offline.saved.collectAsState()
    LaunchedEffect(md.savedSorted, saved.items.size) {
        if (md.savedSorted || saved.items.isEmpty()) return@LaunchedEffect
        val old = saved.items.values.filter { it.video.file == it.audio.file && it.video.height <= 0 && !it.watchAudio && md.saved.none { m -> m.id == it.id } }
        app.store.music.update { m -> m.copy(saved = m.saved + old.map { SongMeta(it.id, it.title, it.author, it.channelId, len = it.lengthSec) }, savedSorted = true) }
    }
    return md.saved.map { it.id }.toSet()
}

/** Library → Downloads: what is being saved, and what is saved (it plays without internet). */
@Composable
fun DownloadsScreen(app: AppState) {
    val saved by app.offline.saved.collectAsState()
    val songs = savedSongIds(app)
    val items = saved.items.values.filter { it.watchAudio || it.id !in songs }.sortedByDescending { it.at }
    var note by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            SectionTitle(tr("Downloads"))
            Text(
                if (items.isEmpty()) tr("Videos you download play here without internet.")
                else tr("{n} videos · {s} on this device").replace("{n}", "${items.size}").replace("{s}", sizeText(items.sumOf { it.size })),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
            )
            // desktop: where the files are, and a button to keep them somewhere else
            if (app.platform.canChooseDownloads) DownloadFolder(app)
            SmartDownloadsCard(app, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
        }
        items(app.offline.pending.values.filter { it.id !in songs }, key = { "p" + it.id }) { v ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    TextButton(onClick = { app.offline.cancel(v.id) }) { Text(tr("Cancel")) }
                }
                val p = app.offline.progress[v.id] ?: 0f
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(items, key = { "s" + it.id }) { s ->
            // (Remove download is in the video's menu already)
            VideoRow(s.asVideo(), app, extra = listOfNotNull(
                if (app.platform.canCopyDownload) tr("Save to Files") to { app.offline.copyToFiles(s.id) }
                else if (app.platform.canPickFolder) tr("Save as one file") to {
                    note = tr("Saving as one file...")
                    app.offline.export(s.id) { p -> note = if (p != null) tr("Saved: ") + p else tr("Couldn't put it into one file.") }
                } else null,
            ))
            Text(
                listOfNotNull(if (s.video.height > 0) "${s.video.height}p" else tr("Audio only"), s.audioName.ifEmpty { null }, s.caption?.name, sizeText(s.size)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
            )
        }
    }
}
