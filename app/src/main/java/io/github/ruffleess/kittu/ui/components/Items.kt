package io.github.ruffleess.kittu.ui.components

import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.ruffleess.kittu.data.Share
import kotlinx.coroutines.launch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.download.DownloadStore
import io.github.ruffleess.kittu.download.Downloads
import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Section
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.LocalRequests
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.open

fun Item.subtitle(): String = when (this) {
    is Song -> listOfNotNull(
        artistsText.ifEmpty { null },
        album?.title,
        duration?.let { formatDuration(it * 1000L) },
    ).joinToString(" • ")
    is Album -> listOfNotNull("Album", artists.joinToString(", ") { it.name }.ifEmpty { null }, year).joinToString(" • ")
    is Artist -> subtitle ?: "Artist"
    is Playlist -> subtitle ?: author ?: "Playlist"
}

@Composable
fun SongMenu(song: Song, expanded: Boolean, onDismiss: () -> Unit, onNavigate: () -> Unit = {}) {
    val player = LocalPlayer.current
    val nav = LocalNavController.current
    val requests = LocalRequests.current
    val library by Library.state.collectAsStateWithLifecycle()
    val downloads by DownloadStore.state.collectAsStateWithLifecycle()
    val account by AccountStore.state.collectAsStateWithLifecycle()
    val liked = library.liked.any { it.id == song.id }
    val disliked = song.id in library.disliked
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloaded = song.id in downloads.songs
    val pending = downloads.pending.any { it.song.id == song.id }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Start radio") },
            leadingIcon = { Icon(Icons.Rounded.Radio, null) },
            onClick = { onDismiss(); player.playRadio(song) },
        )
        DropdownMenuItem(
            text = { Text("Play next") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null) },
            onClick = { onDismiss(); player.playNext(song) },
        )
        DropdownMenuItem(
            text = { Text("Add to queue") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
            onClick = { onDismiss(); player.enqueue(song) },
        )
        DropdownMenuItem(
            text = { Text(if (liked) "Remove from liked" else "Like") },
            leadingIcon = { Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
            onClick = { onDismiss(); Actions.toggle(song) },
        )
        DropdownMenuItem(
            text = { Text(if (disliked) "Remove dislike" else "Dislike") },
            leadingIcon = { Icon(Icons.Rounded.HeartBroken, null) },
            onClick = { onDismiss(); Actions.toggleDislike(song) },
        )
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Rounded.Share, null) },
            onClick = { onDismiss(); scope.launch { Share.send(context, song) } },
        )
        when {
            downloaded -> DropdownMenuItem(
                text = { Text("Remove download") },
                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                onClick = { onDismiss(); Downloads.delete(song.id) },
            )
            pending -> DropdownMenuItem(
                text = { Text("Cancel download") },
                leadingIcon = { Icon(Icons.Rounded.Close, null) },
                onClick = { onDismiss(); Downloads.cancel(song.id) },
            )
            else -> DropdownMenuItem(
                text = { Text("Download") },
                leadingIcon = { Icon(Icons.Rounded.Download, null) },
                onClick = { onDismiss(); requests.download(listOf(song)) },
            )
        }
        DropdownMenuItem(
            text = { Text("Add to playlist") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
            onClick = {
                onDismiss()
                if (account.account != null) requests.addToPlaylist(song) else Actions.message("Sign in to add songs to your playlists")
            },
        )
        song.album?.let { album ->
            DropdownMenuItem(
                text = { Text("Go to album") },
                leadingIcon = { Icon(Icons.Rounded.Album, null) },
                onClick = { onDismiss(); onNavigate(); nav.navigate(Routes.album(album.id)) },
            )
        }
        song.artists.filter { it.id != null }.forEach { artist ->
            DropdownMenuItem(
                text = { Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Person, null) },
                onClick = { onDismiss(); onNavigate(); nav.navigate(Routes.artist(artist.id!!)) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    active: Boolean = false,
    showThumbnail: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val downloads by DownloadStore.state.collectAsStateWithLifecycle()
    val downloaded = song.id in downloads.songs
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null && !showThumbnail) {
            Text(
                text = "$index",
                style = MaterialTheme.typography.titleMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(36.dp),
            )
        } else {
            Thumbnail(song.thumbnail, Modifier.size(48.dp), RoundedCornerShape(6.dp), 120)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (downloaded) {
                    Icon(
                        Icons.Rounded.DownloadDone,
                        contentDescription = "Downloaded",
                        modifier = Modifier.size(16.dp).padding(end = 4.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                if (song.explicit) {
                    Icon(
                        Icons.Rounded.Explicit,
                        contentDescription = "Explicit",
                        modifier = Modifier.size(16.dp).padding(end = 4.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = song.subtitle(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
            }
            SongMenu(song, menu, onDismiss = { menu = false })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemRow(item: Item, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (item is Song) return SongRow(item, onClick, modifier)
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(item.thumbnail, Modifier.size(56.dp), if (item is Artist) CircleShape else RoundedCornerShape(6.dp), 160)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.subtitle(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box { ItemMenu(item, menu, onDismiss = { menu = false }) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemCard(item: Item, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .width(160.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            .padding(8.dp),
    ) {
        Thumbnail(
            item.thumbnail,
            Modifier.fillMaxWidth().aspectRatio(1f),
            if (item is Artist) CircleShape else RoundedCornerShape(12.dp),
            320,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            item.title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            item.subtitle(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box { ItemMenu(item, menu, onDismiss = { menu = false }) }
    }
}

@Composable
fun SectionView(section: Section) {
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    Column {
        if (section.title.isNotEmpty()) SectionTitle(section.title)
        val songs = section.items.filterIsInstance<Song>()
        if (songs.size == section.items.size && songs.size > 4) {
            LazyHorizontalGrid(
                rows = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().height(64.dp * 4),
            ) {
                items(songs, key = { it.id }) { song ->
                    SongRow(song, { player.playRadio(song) }, Modifier.width(320.dp))
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(section.items, key = { it.id }) { item ->
                    ItemCard(item, { nav.open(item, player) })
                }
            }
        }
    }
}
