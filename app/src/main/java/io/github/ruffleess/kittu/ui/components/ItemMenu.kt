package io.github.ruffleess.kittu.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.CollectionPage
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.LocalRequests
import io.github.ruffleess.kittu.ui.Routes
import kotlinx.coroutines.launch

private fun shareText(context: Context, text: String, title: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_TITLE, title)
    context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun ItemMenu(item: Item, expanded: Boolean, onDismiss: () -> Unit) {
    if (item is Song) return SongMenu(item, expanded, onDismiss)
    val player = LocalPlayer.current
    val nav = LocalNavController.current
    val requests = LocalRequests.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library by Library.state.collectAsStateWithLifecycle()
    val saved = with(library) {
        when (item) {
            is Album -> albums.any { it.id == item.id }
            is Playlist -> playlists.any { it.id == item.id }
            is Artist -> artists.any { it.id == item.id }
            else -> false
        }
    }

    fun withSongs(block: (CollectionPage) -> Unit) {
        onDismiss()
        scope.launch {
            runCatching { InnerTube.collection(item.id) }
                .onSuccess { page -> if (page.songs.isEmpty()) Actions.message("Nothing to play here") else block(page) }
                .onFailure { Actions.message("Couldn't load ${item.title}") }
        }
    }

    @Composable
    fun Entry(text: String, icon: ImageVector, onClick: () -> Unit) {
        DropdownMenuItem(
            text = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(icon, null) },
            onClick = onClick,
        )
    }

    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        when (item) {
            is Album, is Playlist -> {
                Entry("Play", Icons.Rounded.PlayArrow) { withSongs { player.playSongs(it.songs) } }
                Entry("Shuffle", Icons.Rounded.Shuffle) { withSongs { player.playSongs(it.songs, shuffle = true) } }
                Entry("Play next", Icons.AutoMirrored.Rounded.PlaylistPlay) { withSongs { player.playNext(it.songs) } }
                Entry("Add to queue", Icons.AutoMirrored.Rounded.PlaylistAdd) { withSongs { player.enqueue(it.songs) } }
                if (item is Playlist) {
                    Entry("Start radio", Icons.Rounded.Radio) {
                        onDismiss()
                        player.playPlaylistRadio("RDAMPL" + item.id.removePrefix("VL"))
                    }
                }
                Entry(if (saved) "Remove from library" else "Save to library", if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) {
                    onDismiss()
                    Actions.toggle(item)
                }
                Entry("Download", Icons.Rounded.Download) {
                    withSongs { page ->
                        val tracks = if (item is Album) page.songs.mapIndexed { index, song -> song.id to index + 1 }.toMap() else emptyMap()
                        requests.download(page.songs, tracks)
                    }
                }
                Entry("Share", Icons.Rounded.Share) {
                    onDismiss()
                    val list = (if (item is Album) item.playlistId else item.id.removePrefix("VL"))
                    if (list != null) {
                        shareText(context, "https://music.youtube.com/playlist?list=$list", item.title)
                    } else {
                        withSongs { page ->
                            val id = page.playlistId?.removePrefix("VL") ?: return@withSongs
                            shareText(context, "https://music.youtube.com/playlist?list=$id", item.title)
                        }
                    }
                }
                if (item is Album) {
                    item.artists.filter { it.id != null }.forEach { artist ->
                        Entry(artist.name, Icons.Rounded.Person) {
                            onDismiss()
                            nav.navigate(Routes.artist(artist.id!!))
                        }
                    }
                }
            }
            is Artist -> {
                Entry("Open", Icons.Rounded.Person) {
                    onDismiss()
                    nav.navigate(Routes.artist(item.id))
                }
                Entry(if (saved) "Unsubscribe" else "Subscribe", if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) {
                    onDismiss()
                    Actions.toggle(item)
                }
                Entry("Share", Icons.Rounded.Share) {
                    onDismiss()
                    shareText(context, "https://music.youtube.com/channel/${item.id}", item.title)
                }
            }
            else -> Unit
        }
    }
}
