package io.github.ruffleess.kittu.innertube

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(val name: String, val id: String? = null)

@Serializable
data class AlbumRef(val title: String, val id: String)

@Serializable
sealed interface Item {
    val id: String
    val title: String
    val thumbnail: String?
}

@Serializable
@SerialName("song")
data class Song(
    override val id: String,
    override val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val album: AlbumRef? = null,
    val duration: Int? = null,
    override val thumbnail: String? = null,
    val explicit: Boolean = false,
) : Item {
    val artistsText: String get() = artists.joinToString(", ") { it.name }
}

@Serializable
@SerialName("album")
data class Album(
    override val id: String,
    override val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val year: String? = null,
    override val thumbnail: String? = null,
    val explicit: Boolean = false,
    val playlistId: String? = null,
) : Item

@Serializable
@SerialName("artist")
data class Artist(
    override val id: String,
    override val title: String,
    override val thumbnail: String? = null,
    val subtitle: String? = null,
) : Item

@Serializable
@SerialName("playlist")
data class Playlist(
    override val id: String,
    override val title: String,
    val author: String? = null,
    override val thumbnail: String? = null,
    val subtitle: String? = null,
) : Item

data class Section(val title: String, val items: List<Item>)

data class Continuation(val token: String, val legacy: Boolean)

data class HomePage(val sections: List<Section>, val continuation: Continuation?)

data class SearchSummary(val top: Item?, val items: List<Item>)

data class ItemsPage(val items: List<Item>, val continuation: Continuation?)

data class CollectionPage(
    val id: String,
    val playlistId: String?,
    val title: String,
    val subtitle: String?,
    val secondSubtitle: String?,
    val description: String?,
    val thumbnail: String?,
    val artists: List<ArtistRef>,
    val songs: List<Song>,
    val more: List<Section>,
    val continuation: Continuation?,
)

data class ArtistPage(
    val artist: Artist,
    val description: String?,
    val sections: List<Section>,
)

data class NextPage(
    val songs: List<Song>,
    val continuation: String?,
    val lyricsId: String?,
)

enum class SearchFilter(val params: String?) {
    All(null),
    Songs("EgWKAQIIAWoMEA4QChADEAQQCRAF"),
    Videos("EgWKAQIQAWoMEA4QChADEAQQCRAF"),
    Albums("EgWKAQIYAWoMEA4QChADEAQQCRAF"),
    Artists("EgWKAQIgAWoMEA4QChADEAQQCRAF"),
    Playlists("EgeKAQQoAEABagwQDhAKEAMQBBAJEAU="),
}

data class Comment(
    val id: String,
    val author: String,
    val avatar: String?,
    val text: String,
    val published: String,
    val likes: String?,
    val replies: String?,
    val isCreator: Boolean,
    val repliesToken: String? = null,
    val liked: Boolean = false,
    val likeAction: String? = null,
    val unlikeAction: String? = null,
    val isReply: Boolean = false,
    val replyParams: String? = null,
)

data class CommentSort(val title: String, val continuation: Continuation, val selected: Boolean)

data class CommentsPage(
    val comments: List<Comment>,
    val continuation: Continuation?,
    val count: String?,
    val createParams: String?,
    val sorts: List<CommentSort> = emptyList(),
)
