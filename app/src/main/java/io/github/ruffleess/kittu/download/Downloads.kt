package io.github.ruffleess.kittu.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.innertube.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

sealed interface Progress {
    data object Queued : Progress
    data class Running(val fraction: Float) : Progress
    data class Failed(val message: String) : Progress
}

object Downloads {
    private lateinit var context: Context
    private val _progress = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> get() = _progress

    fun init(context: Context) {
        this.context = context.applicationContext
        DownloadStore.init(context)
        _progress.value = DownloadStore.state.value.pending.associate { it.song.id to Progress.Queued }
        kick()
    }

    fun isDownloaded(id: String) = DownloadStore.state.value.songs.containsKey(id)

    fun isPending(id: String) = DownloadStore.state.value.pending.any { it.song.id == id }

    fun localUri(id: String): String? {
        val entry = DownloadStore.state.value.songs[id] ?: return null
        if (Storage.exists(context, entry.uri)) return entry.uri
        DownloadStore.update { it.copy(songs = it.songs - id) }
        return null
    }

    fun enqueue(songs: List<Song>, itag: Int? = null, auto: Boolean = false, tracks: Map<String, Int> = emptyMap()) {
        val format = itag?.takeIf { it != Formats.ASK } ?: Prefs.state.value.downloadItag.takeIf { it != Formats.ASK } ?: 251
        val data = DownloadStore.state.value
        val fresh = songs.distinctBy { it.id }.filter { song ->
            song.id !in data.songs && data.pending.none { it.song.id == song.id }
        }
        if (fresh.isEmpty()) return
        DownloadStore.update { current ->
            current.copy(pending = current.pending + fresh.map { PendingDownload(it, format, auto, tracks[it.id]) })
        }
        _progress.update { map -> map + fresh.associate { it.id to Progress.Queued } }
        kick()
    }

    fun cancel(id: String) {
        DownloadStore.update { it.copy(pending = it.pending.filterNot { task -> task.song.id == id }) }
        _progress.update { it - id }
    }

    fun delete(id: String) {
        val entry = DownloadStore.state.value.songs[id] ?: return
        Storage.delete(context, entry.uri)
        DownloadStore.update { it.copy(songs = it.songs - id) }
    }

    fun clearFailed() = _progress.update { map -> map.filterValues { it !is Progress.Failed } }

    internal fun report(id: String, value: Progress?) = _progress.update { if (value == null) it - id else it + (id to value) }

    fun kick() {
        val pending = DownloadStore.state.value.pending
        if (pending.any { !it.auto }) schedule(auto = false)
        if (pending.any { it.auto }) schedule(auto = true)
    }

    private fun schedule(auto: Boolean) {
        val network = if (auto && Prefs.state.value.smart.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setInputData(workDataOf(DownloadWorker.AUTO to auto))
            .addTag("downloads")
            .apply { if (!auto) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            if (auto) "downloads-auto" else "downloads-manual",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
    }
}
