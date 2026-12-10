package io.github.ruffleess.kittu.data

import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Song
import kotlinx.serialization.Serializable

@Serializable
data class LibraryData(
    val liked: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val history: List<Song> = emptyList(),
    val plays: Map<String, Int> = emptyMap(),
    val lastPlayed: Map<String, Long> = emptyMap(),
    val disliked: Set<String> = emptySet(),
)

object Library : JsonStore<LibraryData>("library.json", LibraryData.serializer(), LibraryData()) {
    private const val HISTORY_LIMIT = 300

    fun isSaved(item: Item): Boolean = with(state.value) {
        when (item) {
            is Song -> liked.any { it.id == item.id }
            is Album -> albums.any { it.id == item.id }
            is Artist -> artists.any { it.id == item.id }
            is Playlist -> playlists.any { it.id == item.id }
        }
    }

    fun isDisliked(id: String) = id in state.value.disliked

    fun setDisliked(song: Song, disliked: Boolean) = update { data ->
        data.copy(
            disliked = if (disliked) data.disliked + song.id else data.disliked - song.id,
            liked = if (disliked) data.liked.filterNot { it.id == song.id } else data.liked,
        )
    }

    fun toggle(item: Item) = update { data ->
        fun <T : Item> List<T>.flip(value: T) = if (any { it.id == value.id }) filterNot { it.id == value.id } else listOf(value) + this
        when (item) {
            is Song -> data.copy(liked = data.liked.flip(item), disliked = data.disliked - item.id)
            is Album -> data.copy(albums = data.albums.flip(item))
            is Artist -> data.copy(artists = data.artists.flip(item))
            is Playlist -> data.copy(playlists = data.playlists.flip(item))
        }
    }

    fun addHistory(song: Song) {
        if (!Prefs.state.value.saveHistory) return
        update { data -> data.copy(history = (listOf(song) + data.history.filterNot { it.id == song.id }).take(HISTORY_LIMIT)) }
    }

    fun clearHistory() = update { it.copy(history = emptyList()) }

    fun countPlay(song: Song): Int {
        var count = 0
        update { data ->
            count = (data.plays[song.id] ?: 0) + 1
            data.copy(plays = data.plays + (song.id to count), lastPlayed = data.lastPlayed + (song.id to System.currentTimeMillis()))
        }
        return count
    }
}
