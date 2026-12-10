package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.Load
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.components.ErrorView
import io.github.ruffleess.kittu.ui.components.LoadingView
import io.github.ruffleess.kittu.ui.components.SectionTitle
import io.github.ruffleess.kittu.ui.components.SectionView
import io.github.ruffleess.kittu.ui.components.SongRow
import io.github.ruffleess.kittu.ui.components.Thumbnail
import io.github.ruffleess.kittu.ui.rememberPage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistScreen(id: String, padding: PaddingValues) {
    val model = rememberPage("artist:$id") { InnerTube.artist(id) }
    val state by model.state.collectAsStateWithLifecycle()
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    val library by Library.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val solidBar by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val page = (state as? Load.Done)?.value

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { if (solidBar && page != null) Text(page.artist.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (solidBar) {
                        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    } else {
                        FilledTonalIconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    }
                },
                colors = if (solidBar) TopAppBarDefaults.topAppBarColors() else TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { inner ->
        when (val s = state) {
            Load.Loading -> LoadingView(Modifier.padding(inner))
            is Load.Failed -> ErrorView(s.error, model::load, Modifier.padding(inner))
            is Load.Done -> {
                val data = s.value
                val saved = library.artists.any { it.id == data.artist.id }
                val topSongs = data.sections.firstOrNull { section -> section.items.all { it is Song } }
                LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "header") {
                        Box(Modifier.fillMaxWidth().aspectRatio(1.1f)) {
                            Thumbnail(data.artist.thumbnail, Modifier.fillMaxSize(), RectangleShape, 1080)
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(
                                        0.5f to Color.Transparent,
                                        1f to MaterialTheme.colorScheme.surface,
                                    )
                                )
                            )
                            Text(
                                data.artist.title,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    }
                    item(key = "actions") {
                        Column(Modifier.padding(horizontal = 20.dp)) {
                            data.artist.subtitle?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(12.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { Actions.toggle(data.artist) }) {
                                    Icon(if (saved) Icons.Rounded.Check else Icons.Rounded.PersonAdd, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (saved) "Following" else "Follow")
                                }
                                if (topSongs != null) {
                                    Button(onClick = { player.playSongs(topSongs.items.filterIsInstance<Song>(), shuffle = true) }) {
                                        Icon(Icons.Rounded.Shuffle, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Shuffle")
                                    }
                                }
                            }
                        }
                    }
                    data.sections.forEachIndexed { i, section ->
                        if (section === topSongs) {
                            item(key = "top-title") { SectionTitle(section.title) }
                            val songs = section.items.filterIsInstance<Song>()
                            itemsIndexed(songs, key = { index, song -> "top:$index:${song.id}" }) { index, song ->
                                SongRow(song, { player.playSongs(songs, index) })
                            }
                        } else {
                            item(key = "section:$i") { SectionView(section) }
                        }
                    }
                    data.description?.let { description ->
                        item(key = "about") {
                            var expanded by remember { mutableStateOf(false) }
                            Column(Modifier.clickable { expanded = !expanded }) {
                                SectionTitle("About")
                                Text(
                                    description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = if (expanded) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
