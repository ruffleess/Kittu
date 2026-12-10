package io.github.ruffleess.kittu.data

import io.github.ruffleess.kittu.innertube.Song
import kotlinx.serialization.Serializable

@Serializable
data class SavedQueue(
    val songs: List<Song> = emptyList(),
    val index: Int = 0,
    val position: Long = 0,
    val repeatMode: Int = 0,
    val shuffle: Boolean = false,
    val auto: List<Boolean> = emptyList(),
)

object QueueStore : JsonStore<SavedQueue>("queue.json", SavedQueue.serializer(), SavedQueue())
