package io.github.ruffleess.kittu.download

import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object SmartDownloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val DAY = 24L * 60 * 60 * 1000
    private const val SYNC_INTERVAL = 12L * 60 * 60 * 1000

    private val settings get() = Prefs.state.value.smart

    fun onPlayCounted(song: Song, count: Int) {
        val s = settings
        if (s.enabled && s.playThreshold > 0 && count >= s.playThreshold) request(listOf(song))
    }

    fun onSaved(item: Item) {
        val s = settings
        if (!s.enabled) return
        when (item) {
            is Song -> if (s.liked) request(listOf(item))
            is Album, is Playlist -> if (s.savedCollections) scope.launch { collectionSongs(item.id)?.let(::request) }
            is Artist -> Unit
        }
    }

    private suspend fun collectionSongs(id: String): List<Song>? = runCatching { InnerTube.collection(id).songs }.getOrNull()

    fun onStart() {
        scope.launch {
            cleanup()
            val s = settings
            if (!s.enabled) return@launch
            val now = System.currentTimeMillis()
            if (now - DownloadStore.state.value.lastSmartSync < SYNC_INTERVAL) return@launch
            sync()
        }
    }

    fun syncNow() {
        scope.launch {
            cleanup()
            sync()
        }
    }

    private suspend fun sync() {
        val s = settings
        if (!s.enabled) return
        DownloadStore.update { it.copy(lastSmartSync = System.currentTimeMillis()) }
        val library = Library.state.value
        val wanted = mutableListOf<Song>()
        if (s.liked) wanted += library.liked
        if (s.playThreshold > 0) {
            val byId = (library.history + library.liked).associateBy { it.id }
            wanted += library.plays.filter { it.value >= s.playThreshold }.keys.mapNotNull(byId::get)
        }
        if (s.savedCollections) {
            for (item in library.albums + library.playlists) collectionSongs(item.id)?.let { wanted += it }
        }
        request(wanted)
    }

    private fun estimate(song: Song): Long = (song.duration ?: 240) * 20_000L

    private fun request(songs: List<Song>) {
        val s = settings
        if (!s.enabled) return
        val data = DownloadStore.state.value
        val fresh = songs.distinctBy { it.id }.filter { it.id !in data.songs && data.pending.none { p -> p.song.id == it.id } }
        if (fresh.isEmpty()) return
        val limit = s.maxStorageMb.toLong() * 1_048_576
        if (limit <= 0) return Downloads.enqueue(fresh, auto = true)
        val plays = Library.state.value.lastPlayed
        val evictable = data.songs.values.filter { it.auto }.sortedBy { plays[it.song.id] ?: it.time }.toMutableList()
        var used = data.songs.values.filter { it.auto }.sumOf { it.size } + data.pending.filter { it.auto }.sumOf { estimate(it.song) }
        val accepted = mutableListOf<Song>()
        for (song in fresh) {
            val size = estimate(song)
            while (used + size > limit && evictable.isNotEmpty()) {
                val victim = evictable.removeAt(0)
                Downloads.delete(victim.song.id)
                used -= victim.size
            }
            if (used + size > limit) break
            used += size
            accepted += song
        }
        if (accepted.isNotEmpty()) Downloads.enqueue(accepted, auto = true)
    }

    private fun cleanup() {
        val days = settings.removeAfterDays
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * DAY
        val plays = Library.state.value.lastPlayed
        DownloadStore.state.value.songs.values
            .filter { it.auto && (plays[it.song.id] ?: it.time) < cutoff }
            .forEach { Downloads.delete(it.song.id) }
    }
}
