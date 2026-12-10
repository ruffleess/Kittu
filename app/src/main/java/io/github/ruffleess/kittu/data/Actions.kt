package io.github.ruffleess.kittu.data

import io.github.ruffleess.kittu.download.SmartDownloads
import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

object Actions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> get() = _messages

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    fun toggle(item: Item) {
        val saving = !Library.isSaved(item)
        Library.toggle(item)
        if (saving) SmartDownloads.onSaved(item)
        if (!AccountStore.signedIn) return
        scope.launch {
            runCatching {
                when (item) {
                    is Song -> InnerTube.likeSong(item.id, saving)
                    is Album -> item.playlistId?.let { InnerTube.likePlaylist(it, saving) }
                    is Playlist -> InnerTube.likePlaylist(item.id, saving)
                    is Artist -> InnerTube.subscribe(item.id, saving)
                }
            }.onFailure { message("Couldn't sync with your YouTube Music account") }
        }
    }

    fun toggleDislike(song: Song): Boolean {
        val disliking = !Library.isDisliked(song.id)
        Library.setDisliked(song, disliking)
        if (AccountStore.signedIn) {
            scope.launch {
                runCatching { InnerTube.dislikeSong(song.id, disliking) }
                    .onFailure { message("Couldn't sync with your YouTube Music account") }
            }
        }
        return disliking
    }

    fun addToPlaylist(playlist: Playlist, song: Song) {
        scope.launch {
            runCatching { InnerTube.addToPlaylist(playlist.id, song.id) }
                .onSuccess { message("Added to ${playlist.title}") }
                .onFailure { message("Couldn't add to ${playlist.title}") }
        }
    }
}
