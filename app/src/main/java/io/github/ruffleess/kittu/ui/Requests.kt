package io.github.ruffleess.kittu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.download.AudioFormat
import io.github.ruffleess.kittu.download.Downloader
import io.github.ruffleess.kittu.download.Downloads
import io.github.ruffleess.kittu.download.Formats
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.components.ItemRow

data class DownloadAsk(val songs: List<Song>, val tracks: Map<String, Int>)

class Requests {
    var download by mutableStateOf<DownloadAsk?>(null)
    var addTo by mutableStateOf<Song?>(null)

    fun download(songs: List<Song>, tracks: Map<String, Int> = emptyMap()) {
        if (songs.isEmpty()) return
        if (Prefs.state.value.downloadItag == Formats.ASK) {
            download = DownloadAsk(songs, tracks)
        } else {
            start(songs, null, tracks)
        }
    }

    fun start(songs: List<Song>, itag: Int?, tracks: Map<String, Int>) {
        Downloads.enqueue(songs, itag, tracks = tracks)
        Actions.message(if (songs.size == 1) "Downloading ${songs.first().title}" else "Downloading ${songs.size} songs")
    }

    fun addToPlaylist(song: Song) {
        addTo = song
    }
}

val LocalRequests = staticCompositionLocalOf<Requests> { error("No requests") }

@Composable
fun RequestDialogs(requests: Requests) {
    requests.download?.let { ask -> FormatDialog(ask, onDismiss = { requests.download = null }) { itag ->
        requests.download = null
        requests.start(ask.songs, itag, ask.tracks)
    } }
    requests.addTo?.let { song -> PlaylistDialog(song) { requests.addTo = null } }
}

@Composable
private fun FormatDialog(ask: DownloadAsk, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val single = ask.songs.singleOrNull()
    val formats by produceState<List<AudioFormat>?>(if (single == null) Formats.known else null, single?.id) {
        if (single != null) {
            value = runCatching { Downloader.streams(single.id).map(Formats::of).distinctBy { it.itag }.sortedWith(compareByDescending<AudioFormat> { it.isOpus }.thenByDescending { it.bitrate }) }
                .getOrDefault(Formats.known)
        }
    }
    var selected by remember { mutableIntStateOf(251) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (single != null) "Download format" else "Format for ${ask.songs.size} songs") },
        text = {
            Column {
                val list = formats
                if (list == null) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    if (list.none { it.itag == selected }) list.firstOrNull()?.let { selected = it.itag }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(list, key = { it.itag }) { format ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = selected == format.itag) { selected = format.itag }
                                    .padding(vertical = 6.dp),
                            ) {
                                RadioButton(selected = selected == format.itag, onClick = null)
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(format.title, style = MaterialTheme.typography.bodyLarge)
                                    Text(format.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Text(
                    "YouTube Music has no lossless (FLAC) audio. Files are saved exactly as streamed, without re-encoding.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }, enabled = formats != null) { Text("Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PlaylistDialog(song: Song, onDismiss: () -> Unit) {
    val playlists by produceState<Result<List<Playlist>>?>(null) {
        value = runCatching {
            InnerTube.library("FEmusic_liked_playlists").items.filterIsInstance<Playlist>().filter { it.id != "LM" && it.id != "SE" }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            val result = playlists
            when {
                result == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                result.isFailure -> Text("Couldn't load your playlists")
                result.getOrThrow().isEmpty() -> Text("You don't have any playlists yet")
                else -> LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(result.getOrThrow(), key = { it.id }) { playlist ->
                        ItemRow(playlist, {
                            Actions.addToPlaylist(playlist, song)
                            onDismiss()
                        })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
