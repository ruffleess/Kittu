package io.github.ruffleess.kittu.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.ruffleess.kittu.MainActivity
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.download.SmartDownloads
import io.github.ruffleess.kittu.data.QueueStore
import io.github.ruffleess.kittu.data.SavedQueue
import io.github.ruffleess.kittu.extractor.StreamResolver
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.net.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

class PlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var player: ExoPlayer
    private lateinit var cache: SimpleCache
    private var session: MediaSession? = null
    private val retried = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        cache = SimpleCache(
            File(cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024),
            StandaloneDatabaseProvider(this),
        )
        val upstream = OkHttpDataSource.Factory(Http.client).setUserAgent(Http.USER_AGENT)
        val resolving = ResolvingDataSource.Factory(upstream) { spec -> resolve(spec) }
        val cached = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(resolving)
            .setCacheKeyFactory { spec -> spec.key ?: spec.uri.toString() }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val dataSource = RoutingDataSource.Factory(DefaultDataSource.Factory(this), cached)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(listener)

        val intent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(intent)
            .setCallback(callback)
            .build()

        restore()
        scope.launch {
            while (isActive) {
                delay(10_000)
                save()
            }
        }
        scope.launch {
            Prefs.state.map { it.audioOffload }.distinctUntilChanged().collect(::applyOffload)
        }
        scope.launch {
            while (isActive) {
                delay(1000)
                trackPlay()
            }
        }
    }

    private var playId: String? = null
    private var playedMs = 0L
    private var counted = false

    private fun trackPlay() {
        val item = player.currentMediaItem ?: return
        if (item.mediaId != playId) {
            playId = item.mediaId
            playedMs = 0
            counted = false
        }
        if (!player.isPlaying) return
        playedMs += 1000
        val duration = player.duration.takeIf { it > 0 } ?: return
        if (!counted && playedMs >= minOf(30_000L, duration / 2)) {
            counted = true
            val song = item.toSong() ?: return
            val count = Library.countPlay(song)
            SmartDownloads.onPlayCounted(song, count)
            HistorySync.report(song.id, (playedMs / 1000).toInt(), (duration / 1000).toInt())
        }
    }

    private fun applyOffload(enabled: Boolean) {
        val preferences = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(
                if (enabled) TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                else TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
            )
            .setIsGaplessSupportRequired(false)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(preferences)
            .build()
    }

    private fun resolve(spec: DataSpec): DataSpec {
        if (spec.uri.scheme != STREAM_SCHEME) return spec
        val id = spec.uri.host ?: return spec
        val stream = StreamResolver.resolve(id)
        return spec.withUri(stream.url.toUri()).withAdditionalHeaders(stream.headers)
    }

    private val callback = object : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.withStream() }.toMutableList())
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.toSong()?.let(Library::addHistory)
            extendRadio()
            save()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            extendRadio()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) save()
        }

        override fun onPlayerError(error: PlaybackException) {
            val id = player.currentMediaItem?.mediaId ?: return
            if (retried.add(id)) {
                StreamResolver.invalidate(id)
                player.seekTo(player.currentMediaItemIndex, player.currentPosition)
                player.prepare()
                player.play()
            } else if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) player.currentMediaItem?.mediaId?.let(retried::remove)
        }
    }

    private fun extendRadio() {
        val playlistId = Radio.playlistId ?: return
        val token = Radio.continuation ?: return
        if (Radio.loading || player.mediaItemCount - player.currentMediaItemIndex > 5) return
        Radio.loading = true
        scope.launch {
            runCatching { InnerTube.next(null, playlistId, token) }.onSuccess { page ->
                if (Radio.playlistId == playlistId) {
                    val existing = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
                    player.addMediaItems(page.songs.filter { it.id !in existing }.map { it.toMediaItem() })
                    Radio.continuation = page.continuation
                }
            }
            Radio.loading = false
        }
    }

    private fun save() {
        if (!::player.isInitialized) return
        val songs = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toSong() }
        QueueStore.update {
            SavedQueue(
                songs = songs,
                index = player.currentMediaItemIndex.coerceAtLeast(0),
                position = player.currentPosition.coerceAtLeast(0),
                repeatMode = player.repeatMode,
                shuffle = player.shuffleModeEnabled,
            )
        }
    }

    private fun restore() {
        QueueStore.init(this)
        val saved = QueueStore.state.value
        if (saved.songs.isEmpty()) return
        player.setMediaItems(saved.songs.map { it.toMediaItem() }, saved.index.coerceIn(0, saved.songs.lastIndex), saved.position)
        player.repeatMode = saved.repeatMode
        player.shuffleModeEnabled = saved.shuffle
        player.prepare()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            save()
            stopSelf()
        }
    }

    override fun onDestroy() {
        save()
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        cache.release()
        super.onDestroy()
    }
}
