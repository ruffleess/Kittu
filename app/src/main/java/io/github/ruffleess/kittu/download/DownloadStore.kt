package io.github.ruffleess.kittu.download

import io.github.ruffleess.kittu.data.JsonStore
import io.github.ruffleess.kittu.innertube.Song
import kotlinx.serialization.Serializable

@Serializable
data class DownloadedSong(
    val song: Song,
    val uri: String,
    val itag: Int,
    val codec: String,
    val bitrate: Int,
    val sampleRate: Int,
    val size: Long,
    val time: Long,
    val auto: Boolean,
)

@Serializable
data class PendingDownload(
    val song: Song,
    val itag: Int,
    val auto: Boolean,
    val track: Int? = null,
)

@Serializable
data class DownloadData(
    val songs: Map<String, DownloadedSong> = emptyMap(),
    val pending: List<PendingDownload> = emptyList(),
    val lastSmartSync: Long = 0,
)

object DownloadStore : JsonStore<DownloadData>("downloads.json", DownloadData.serializer(), DownloadData())
