package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.download.DownloadStore
import io.github.ruffleess.kittu.download.Downloads
import io.github.ruffleess.kittu.download.Progress
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.ItemsPage
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.Load
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.components.ErrorView
import io.github.ruffleess.kittu.ui.components.ItemRow
import io.github.ruffleess.kittu.ui.components.LoadingView
import io.github.ruffleess.kittu.ui.components.SongRow
import io.github.ruffleess.kittu.ui.components.Thumbnail
import io.github.ruffleess.kittu.ui.open
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val browseId: String?) {
    Liked("Liked", "VLLM"),
    Playlists("Playlists", "FEmusic_liked_playlists"),
    Albums("Albums", "FEmusic_liked_albums"),
    Artists("Artists", "FEmusic_library_corpus_track_artists"),
    History("History", "FEmusic_history"),
    Downloads("Downloads", null),
}

class RemoteLibraryViewModel(private val browseId: String) : ViewModel() {
    private val _state = MutableStateFlow<Load<ItemsPage>>(Load.Loading)
    val state: StateFlow<Load<ItemsPage>> get() = _state
    val refreshing = MutableStateFlow(false)
    private var loadingMore = false

    init {
        load()
    }

    fun load(refresh: Boolean = false) {
        if (refresh) refreshing.value = true else _state.value = Load.Loading
        viewModelScope.launch {
            val result = runCatching { InnerTube.library(browseId) }
            if (!refresh || result.isSuccess) _state.value = result.fold({ Load.Done(it) }, { Load.Failed(it) })
            refreshing.value = false
        }
    }

    fun more() {
        val page = (_state.value as? Load.Done)?.value ?: return
        val token = page.continuation ?: return
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { InnerTube.library(browseId, token) }.onSuccess { next ->
                _state.value = Load.Done(ItemsPage((page.items + next.items).distinctBy { it.id }, next.continuation))
            }.onFailure {
                _state.value = Load.Done(page.copy(continuation = null))
            }
            loadingMore = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(padding: PaddingValues) {
    val nav = LocalNavController.current
    val account by AccountStore.state.collectAsStateWithLifecycle()
    val library by Library.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Liked) }
    val signedIn = account.account != null

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Library") },
                actions = {
                    if (!signedIn && tab == Tab.History && library.history.isNotEmpty()) {
                        IconButton(onClick = Library::clearHistory) { Icon(Icons.Rounded.DeleteSweep, "Clear history") }
                    }
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) {
                        val avatar = account.account?.avatar
                        if (avatar != null) Thumbnail(avatar, Modifier.size(32.dp), CircleShape, 96)
                        else Icon(Icons.Rounded.Settings, "Settings")
                    }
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
            when {
                tab == Tab.Downloads -> DownloadsContent(padding)
                signedIn && tab.browseId != null -> RemoteContent(tab.browseId!!, padding)
                else -> LocalContent(tab, padding)
            }
        }
    }
}

@Composable
private fun Empty(text: String, padding: PaddingValues) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun LazyListScope.songActions(songs: List<Song>, play: (List<Song>, Boolean) -> Unit) {
    item(key = "actions") {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { play(songs, false) }) {
                Icon(Icons.Rounded.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("Play all")
            }
            FilledTonalButton(onClick = { play(songs, true) }) {
                Icon(Icons.Rounded.Shuffle, null)
                Spacer(Modifier.width(8.dp))
                Text("Shuffle")
            }
        }
    }
}

@Composable
private fun ItemList(items: List<Item>, padding: PaddingValues, footer: LazyListScope.() -> Unit = {}, state: LazyListState = rememberLazyListState()) {
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    LazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        val songs = items.filterIsInstance<Song>()
        if (songs.size == items.size) {
            songActions(songs) { list, shuffle -> player.playSongs(list, shuffle = shuffle) }
            itemsIndexed(songs, key = { i, song -> "$i:${song.id}" }) { index, song ->
                SongRow(song, { player.playSongs(songs, index) })
            }
        } else {
            items(items, key = { it.id }) { item -> ItemRow(item, { nav.open(item, player) }) }
        }
        footer()
    }
}

@Composable
private fun LocalContent(tab: Tab, padding: PaddingValues) {
    val library by Library.state.collectAsStateWithLifecycle()
    val items: List<Item> = when (tab) {
        Tab.Liked -> library.liked
        Tab.History -> library.history
        Tab.Albums -> library.albums
        Tab.Artists -> library.artists
        Tab.Playlists -> library.playlists
        Tab.Downloads -> emptyList()
    }
    if (items.isEmpty()) Empty("Nothing here yet", padding) else ItemList(items, padding)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteContent(browseId: String, padding: PaddingValues) {
    val model: RemoteLibraryViewModel = viewModel(key = "library:$browseId") { RemoteLibraryViewModel(browseId) }
    val state by model.state.collectAsStateWithLifecycle()
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state) { if (nearEnd) model.more() }
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { model.load(refresh = true) }, modifier = Modifier.fillMaxSize()) {
        when (val s = state) {
            Load.Loading -> LoadingView()
            is Load.Failed -> ErrorView(s.error, { model.load() })
            is Load.Done -> if (s.value.items.isEmpty()) Empty("Nothing here yet", padding) else ItemList(
                s.value.items,
                padding,
                footer = {
                    if (s.value.continuation != null) item(key = "more") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(32.dp))
                        }
                    }
                },
                state = list,
            )
        }
    }
}

@Composable
private fun DownloadsContent(padding: PaddingValues) {
    val player = LocalPlayer.current
    val data by DownloadStore.state.collectAsStateWithLifecycle()
    val progress by Downloads.progress.collectAsStateWithLifecycle()
    val done = data.songs.values.sortedByDescending { it.time }
    val songs = done.map { it.song }
    val failed = progress.filterValues { it is Progress.Failed }
    if (done.isEmpty() && data.pending.isEmpty() && failed.isEmpty()) return Empty("No downloads yet", padding)
    LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        item(key = "summary") {
            val size = done.sumOf { it.size }
            Text(
                "${done.size} songs · %.1f GB".format(size / 1_073_741_824.0) + if (data.pending.isNotEmpty()) " · ${data.pending.size} queued" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (songs.isNotEmpty()) songActions(songs) { list, shuffle -> player.playSongs(list, shuffle = shuffle) }
        items(data.pending, key = { "pending:${it.song.id}" }) { task ->
            val state = progress[task.song.id]
            Column {
                SongRow(task.song, {}, trailing = {
                    IconButton(onClick = { Downloads.cancel(task.song.id) }) { Icon(Icons.Rounded.Close, "Cancel") }
                })
                LinearProgressIndicator(
                    progress = { (state as? Progress.Running)?.fraction ?: 0f },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
        if (failed.isNotEmpty()) {
            item(key = "failed") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${failed.size} downloads failed: " + (failed.values.first() as Progress.Failed).message,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = Downloads::clearFailed) { Icon(Icons.Rounded.Close, "Dismiss") }
                }
            }
        }
        itemsIndexed(done, key = { _, entry -> "done:${entry.song.id}" }) { index, entry ->
            Column {
                SongRow(entry.song, { player.playSongs(songs, index) }, trailing = {
                    IconButton(onClick = { Downloads.delete(entry.song.id) }) { Icon(Icons.Rounded.DeleteOutline, "Delete") }
                })
                Text(
                    "${entry.codec} ${entry.bitrate} kbps · " + "%.1f kHz".format(entry.sampleRate / 1000.0).replace(".0 kHz", " kHz") +
                        " · %.1f MB".format(entry.size / 1_048_576.0) + if (entry.auto) " · smart" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 80.dp, bottom = 6.dp),
                )
            }
        }
    }
}
