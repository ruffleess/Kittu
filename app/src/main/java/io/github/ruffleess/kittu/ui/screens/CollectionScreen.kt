package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.download.DownloadStore
import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.CollectionPage
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.ui.Load
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.LocalRequests
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.components.ErrorView
import io.github.ruffleess.kittu.ui.components.LoadingView
import io.github.ruffleess.kittu.ui.components.SectionView
import io.github.ruffleess.kittu.ui.components.SongRow
import io.github.ruffleess.kittu.ui.components.Thumbnail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class CollectionViewModel(private val id: String) : ViewModel() {
    private val _state = MutableStateFlow<Load<CollectionPage>>(Load.Loading)
    val state: StateFlow<Load<CollectionPage>> get() = _state
    private var loadingMore = false

    init {
        load()
    }

    fun load() {
        _state.value = Load.Loading
        viewModelScope.launch {
            _state.value = runCatching { InnerTube.collection(id) }.fold({ Load.Done(it) }, { Load.Failed(it) })
        }
    }

    fun more() {
        val page = (_state.value as? Load.Done)?.value ?: return
        val token = page.continuation ?: return
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { InnerTube.collectionContinuation(token) }.onSuccess { (songs, next) ->
                _state.value = Load.Done(page.copy(songs = (page.songs + songs).distinctBy { it.id }, continuation = next))
            }.onFailure {
                _state.value = Load.Done(page.copy(continuation = null))
            }
            loadingMore = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(id: String, padding: PaddingValues) {
    val model: CollectionViewModel = viewModel(key = "collection:$id") { CollectionViewModel(id) }
    val state by model.state.collectAsStateWithLifecycle()
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    val library by Library.state.collectAsStateWithLifecycle()
    val playerState by player.state.collectAsStateWithLifecycle()
    val downloads by DownloadStore.state.collectAsStateWithLifecycle()
    val requests = LocalRequests.current
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val list = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state) { if (nearEnd) model.more() }
    val isAlbum = id.startsWith("MPRE")
    val page = (state as? Load.Done)?.value
    val showTitle by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { if (showTitle && page != null) Text(page.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { inner ->
        when (val s = state) {
            Load.Loading -> LoadingView(Modifier.padding(inner))
            is Load.Failed -> ErrorView(s.error, model::load, Modifier.padding(inner))
            is Load.Done -> {
                val data = s.value
                val item = if (isAlbum) {
                    Album(data.id, data.title, data.artists, data.subtitle?.substringAfterLast(" • "), data.thumbnail, playlistId = data.playlistId)
                } else {
                    Playlist(data.id.removePrefix("VL"), data.title, data.artists.joinToString(", ") { it.name }.ifEmpty { null }, data.thumbnail, data.secondSubtitle)
                }
                val saved = if (isAlbum) library.albums.any { it.id == item.id } else library.playlists.any { it.id == item.id }
                LazyColumn(
                    state = list,
                    contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "header") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                        ) {
                            Thumbnail(data.thumbnail, Modifier.size(240.dp), RoundedCornerShape(20.dp), 720)
                            Spacer(Modifier.height(20.dp))
                            Text(
                                data.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                            if (data.artists.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    data.artists.forEach { artist ->
                                        TextButton(
                                            onClick = { artist.id?.let { nav.navigate(Routes.artist(it)) } },
                                            enabled = artist.id != null,
                                        ) { Text(artist.name, style = MaterialTheme.typography.titleMedium) }
                                    }
                                }
                            }
                            listOfNotNull(data.subtitle, data.secondSubtitle).forEach {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(onClick = { player.playSongs(data.songs) }, enabled = data.songs.isNotEmpty()) {
                                    Icon(Icons.Rounded.PlayArrow, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Play")
                                }
                                FilledTonalButton(onClick = { player.playSongs(data.songs, shuffle = true) }, enabled = data.songs.isNotEmpty()) {
                                    Icon(Icons.Rounded.Shuffle, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Shuffle")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalIconButton(onClick = { Actions.toggle(item) }) {
                                    Icon(if (saved) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd, "Save")
                                }
                                val allDownloaded = data.songs.isNotEmpty() && data.songs.all { it.id in downloads.songs }
                                FilledTonalIconButton(
                                    onClick = {
                                        val tracks = if (isAlbum) data.songs.mapIndexed { index, song -> song.id to index + 1 }.toMap() else emptyMap()
                                        requests.download(data.songs, tracks)
                                    },
                                    enabled = data.songs.isNotEmpty() && !allDownloaded,
                                ) {
                                    Icon(if (allDownloaded) Icons.Rounded.DownloadDone else Icons.Rounded.Download, "Download all")
                                }
                                FilledTonalIconButton(onClick = { player.enqueue(data.songs) }, enabled = data.songs.isNotEmpty()) {
                                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to queue")
                                }
                                if (!isAlbum) {
                                    FilledTonalIconButton(onClick = { player.playPlaylistRadio("RDAMPL" + data.id.removePrefix("VL")) }) {
                                        Icon(Icons.Rounded.Radio, "Radio")
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                    itemsIndexed(data.songs, key = { i, song -> "$i:${song.id}" }) { index, song ->
                        SongRow(
                            song = song,
                            onClick = { player.playSongs(data.songs, index) },
                            index = index + 1,
                            active = playerState.current?.id == song.id,
                            showThumbnail = !isAlbum,
                        )
                    }
                    if (data.continuation != null) {
                        item(key = "more") {
                            Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(Modifier.size(32.dp))
                            }
                        }
                    }
                    data.description?.let { description ->
                        item(key = "description") {
                            var expanded by remember { mutableStateOf(false) }
                            Text(
                                description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clickable { expanded = !expanded }
                                    .padding(16.dp),
                            )
                        }
                    }
                    data.more.forEachIndexed { i, section ->
                        item(key = "section:$i") { SectionView(section) }
                    }
                }
            }
        }
    }
}
