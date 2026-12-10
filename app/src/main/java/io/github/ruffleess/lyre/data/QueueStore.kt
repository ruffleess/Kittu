package io.github.ruffleess.lyre.data

import io.github.ruffleess.lyre.innertube.Song
import kotlinx.serialization.Serializable

@Serializable
data class SavedQueue(
    val songs: List<Song> = emptyList(),
    val index: Int = 0,
    val position: Long = 0,
    val repeatMode: Int = 0,
    val shuffle: Boolean = false,
)

object QueueStore : JsonStore<SavedQueue>("queue.json", SavedQueue.serializer(), SavedQueue())
