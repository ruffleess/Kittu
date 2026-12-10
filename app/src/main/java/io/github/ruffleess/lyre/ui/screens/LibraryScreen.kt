package io.github.ruffleess.lyre.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.lyre.data.Library
import io.github.ruffleess.lyre.innertube.Item
import io.github.ruffleess.lyre.innertube.Song
import io.github.ruffleess.lyre.ui.LocalNavController
import io.github.ruffleess.lyre.ui.LocalPlayer
import io.github.ruffleess.lyre.ui.Routes
import io.github.ruffleess.lyre.ui.components.ItemRow
import io.github.ruffleess.lyre.ui.components.SongRow
import io.github.ruffleess.lyre.ui.open

private enum class Tab(val label: String) { Liked("Liked"), History("History"), Albums("Albums"), Artists("Artists"), Playlists("Playlists") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(padding: PaddingValues) {
    val library by Library.state.collectAsStateWithLifecycle()
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    var tab by rememberSaveable { mutableStateOf(Tab.Liked) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Library") },
                actions = {
                    if (tab == Tab.History && library.history.isNotEmpty()) {
                        IconButton(onClick = Library::clearHistory) { Icon(Icons.Rounded.DeleteSweep, "Clear history") }
                    }
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) { Icon(Icons.Rounded.Settings, "Settings") }
                },
            )
        },
    ) { inner ->
        Column(Modifier.padding(inner)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Tab.entries) { entry ->
                    FilterChip(selected = tab == entry, onClick = { tab = entry }, label = { Text(entry.label) })
                }
            }
            val items: List<Item> = when (tab) {
                Tab.Liked -> library.liked
                Tab.History -> library.history
                Tab.Albums -> library.albums
                Tab.Artists -> library.artists
                Tab.Playlists -> library.playlists
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                return@Column
            }
            LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
                val songs = items.filterIsInstance<Song>()
                if (songs.isNotEmpty()) {
                    item(key = "actions") {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { player.playSongs(songs) }) {
                                Icon(Icons.Rounded.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Play all")
                            }
                            FilledTonalButton(onClick = { player.playSongs(songs, shuffle = true) }) {
                                Icon(Icons.Rounded.Shuffle, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Shuffle")
                            }
                        }
                    }
                    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                        SongRow(song, { player.playSongs(songs, index) })
                    }
                } else {
                    items(items, key = { it.id }) { item -> ItemRow(item, { nav.open(item, player) }) }
                }
            }
        }
    }
}
