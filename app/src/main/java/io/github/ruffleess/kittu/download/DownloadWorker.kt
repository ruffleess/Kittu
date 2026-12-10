package io.github.ruffleess.kittu.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.ruffleess.kittu.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        const val AUTO = "auto"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 7001
        private const val PARALLEL = 3

        fun createChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private val auto = params.inputData.getBoolean(AUTO, false)
    private var lastUpdate = 0L

    private fun info(title: String, progress: Float?, remaining: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(if (remaining > 1) "$remaining songs left" else null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID + if (auto) 1 else 0, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID + if (auto) 1 else 0, notification)
        }
    }

    private suspend fun foreground(title: String, progress: Float?, remaining: Int) {
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 700) return
        lastUpdate = now
        runCatching { setForeground(info(title, progress, remaining)) }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info("Downloading", null, 0)

    override suspend fun doWork(): Result = coroutineScope {
        val active = mutableSetOf<String>()
        val lock = Mutex()
        var stopped = false
        suspend fun next(): PendingDownload? = lock.withLock {
            DownloadStore.state.value.pending.firstOrNull { it.auto == auto && it.song.id !in active }?.also { active.add(it.song.id) }
        }
        val workers = List(PARALLEL) {
            launch {
                while (true) {
                    val task = next() ?: break
                    val id = task.song.id
                    val remaining = DownloadStore.state.value.pending.count { it.auto == auto }
                    foreground("Downloading ${task.song.title}", null, remaining)
                    Downloads.report(id, Progress.Running(0f))
                    val result = runCatching {
                        Downloader.download(applicationContext, task) { fraction -> Downloads.report(id, Progress.Running(fraction)) }
                    }
                    val stillWanted = DownloadStore.state.value.pending.any { it.song.id == id }
                    result.onSuccess { entry ->
                        DownloadStore.update { data ->
                            data.copy(
                                songs = if (stillWanted) data.songs + (id to entry) else data.songs,
                                pending = data.pending.filterNot { it.song.id == id },
                            )
                        }
                        if (!stillWanted) Storage.delete(applicationContext, entry.uri)
                        Downloads.report(id, null)
                    }.onFailure { error ->
                        if (isStopped) {
                            stopped = true
                            return@launch
                        }
                        DownloadStore.update { data -> data.copy(pending = data.pending.filterNot { it.song.id == id }) }
                        Downloads.report(id, if (auto) null else Progress.Failed(error.message ?: "Download failed"))
                    }
                    lock.withLock { active.remove(id) }
                }
            }
        }
        workers.joinAll()
        if (stopped) Result.retry() else Result.success()
    }
}
