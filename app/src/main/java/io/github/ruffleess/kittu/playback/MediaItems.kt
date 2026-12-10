package io.github.ruffleess.kittu.playback

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.ruffleess.kittu.data.storeJson
import io.github.ruffleess.kittu.innertube.Song

const val STREAM_SCHEME = "kittu"
private const val SONG_KEY = "song"
private const val AUTO_KEY = "auto"

fun artwork(url: String?, size: Int = 544): String? {
    if (url == null) return null
    val resized = Regex("=w\\d+-h\\d+").let { if (it.containsMatchIn(url)) url.replace(it, "=w$size-h$size") else url }
    return Regex("=s\\d+").let { if (it.containsMatchIn(resized)) resized.replace(it, "=s$size") else resized }
}

fun Song.toMediaItem(auto: Boolean = false): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri("$STREAM_SCHEME://$id")
    .setCustomCacheKey(id)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artistsText)
            .setAlbumTitle(album?.title)
            .setArtworkUri(artwork(thumbnail)?.toUri())
            .setDurationMs(duration?.let { it * 1000L })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(Bundle().apply {
                putString(SONG_KEY, storeJson.encodeToString(Song.serializer(), this@toMediaItem))
                putBoolean(AUTO_KEY, auto)
            })
            .build()
    )
    .build()

fun MediaItem.toSong(): Song? = mediaMetadata.extras?.getString(SONG_KEY)?.let {
    runCatching { storeJson.decodeFromString(Song.serializer(), it) }.getOrNull()
} ?: mediaId.takeIf { it.isNotEmpty() }?.let {
    Song(id = it, title = mediaMetadata.title?.toString().orEmpty(), thumbnail = mediaMetadata.artworkUri?.toString())
}

val MediaItem.isAuto: Boolean get() = mediaMetadata.extras?.getBoolean(AUTO_KEY) == true

fun MediaItem.withAuto(auto: Boolean): MediaItem {
    if (isAuto == auto) return this
    val extras = Bundle(mediaMetadata.extras ?: Bundle()).apply { putBoolean(AUTO_KEY, auto) }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

fun MediaItem.withStream(): MediaItem =
    if (localConfiguration != null) this else (toSong()?.toMediaItem(isAuto) ?: this)
