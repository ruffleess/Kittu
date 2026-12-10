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
import androidx.media3.datasource.cache.CacheWriter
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
import io.github.ruffleess.kittu.data.Stats
import io.github.ruffleess.kittu.download.Downloads
import io.github.ruffleess.kittu.download.SmartDownloads
import io.github.ruffleess.kittu.data.QueueStore
import io.github.ruffleess.kittu.data.SavedQueue
import io.github.ruffleess.kittu.extractor.StreamResolver
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.net.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    private lateinit var cached: CacheDataSource.Factory
    private var preloadJob: Job? = null
    private var preloadedFor: String? = null
    private var session: MediaSession? = null
    private val retried = mutableSetOf<String>()

    override fun onCreate() {
        super.onCreate()
        cache = SimpleCache(
            File(cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024),
            StandaloneDatabaseProvider(this),
        )
        val upstream = ChunkedDataSource.Factory(OkHttpDataSource.Factory(Http.client).setUserAgent(Http.USER_AGENT))
        val resolving = ResolvingDataSource.Factory(upstream) { spec -> resolve(spec) }
        cached = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(resolving)
            .setCacheKeyFactory { spec -> spec.key ?: spec.uri.toString() }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val dataSource = RoutingDataSource.Factory(DefaultDataSource.Factory(this), cached)

        player = ExoPlayer.Builder(this, EdgeSilenceRenderersFactory(this))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setLoadControl(WholeSongLoadControl())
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
                trimEdges()
                resolveNext()
                preload()
            }
        }
    }

    private var playId: String? = null
    private var playedMs = 0L
    private var counted = false

    private var playSong: Song? = null

    private fun trackPlay() {
        val item = player.currentMediaItem ?: return
        if (item.mediaId != playId) {
            playId = item.mediaId
            playSong = item.toSong()
            playedMs = 0
            counted = false
        }
        if (!player.isPlaying) return
        playedMs += 1000
        playSong?.let { Stats.listened(it, 1000) }
        val duration = player.duration.takeIf { it > 0 } ?: return
        if (!counted && playedMs >= minOf(30_000L, duration / 2)) {
            counted = true
            val song = item.toSong() ?: return
            Stats.played(song)
            val count = Library.countPlay(song)
            SmartDownloads.onPlayCounted(song, count)
            HistorySync.report(song.id, (playedMs / 1000).toInt(), (duration / 1000).toInt())
        }
    }

    private fun trimEdges() {
        val settings = Prefs.state.value
        val want = EdgeSilence.shouldTrim(settings.gapless && !settings.audioOffload, player.currentPosition, player.duration)
        if (player.skipSilenceEnabled != want) player.skipSilenceEnabled = want
    }

    private var resolvingNext: String? = null

    private fun resolveNext() {
        val duration = player.duration
        if (duration <= 0 || duration - player.currentPosition > 60_000) return
        val index = player.nextMediaItemIndex
        if (index == C.INDEX_UNSET) return
        val id = player.getMediaItemAt(index).mediaId
        if (id == resolvingNext || Downloads.isDownloaded(id) || StreamResolver.cached(id) != null) return
        resolvingNext = id
        scope.launch(Dispatchers.IO) { runCatching { StreamResolver.resolve(id) } }
    }

    private fun preload() {
        val item = player.currentMediaItem ?: return
        if (preloadedFor == item.mediaId) return
        val settings = Prefs.state.value
        val duration = player.duration
        val complete = Downloads.isDownloaded(item.mediaId) ||
            (duration > 0 && player.bufferedPosition >= duration - 1000)
        if (!complete) return
        preloadedFor = item.mediaId
        preloadJob?.cancel()
        if (settings.preloadCount <= 0) return
        val timeline = player.currentTimeline
        val ids = mutableListOf<String>()
        var index = player.currentMediaItemIndex
        val repeat = if (player.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        while (ids.size < settings.preloadCount && !timeline.isEmpty) {
            index = timeline.getNextWindowIndex(index, repeat, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET || index == player.currentMediaItemIndex) break
            val id = player.getMediaItemAt(index).mediaId
            if (id in ids) break
            ids += id
        }
        val length = if (settings.preloadKb <= 0) C.LENGTH_UNSET.toLong() else settings.preloadKb * 1024L
        preloadJob = scope.launch(Dispatchers.IO) {
            for (id in ids) {
                if (Downloads.isDownloaded(id)) continue
                val spec = DataSpec.Builder().setUri("$STREAM_SCHEME://$id").setKey(id).setLength(length).build()
                val writer = CacheWriter(cached.createDataSource(), spec, null, null)
                val handle = coroutineContext[Job]?.invokeOnCompletion { writer.cancel() }
                runCatching { writer.cache() }
                handle?.dispose()
                if (!isActive) break
            }
        }
    }

    private fun resetPreload() {
        preloadJob?.cancel()
        preloadJob = null
        preloadedFor = null
    }

    private fun applyOffload(enabled: Boolean) {
        val preferences = TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(
                if (enabled) TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                else TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
            )
            .setIsGaplessSupportRequired(true)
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
            resetPreload()
            if (mediaItem != null && mediaItem.isAuto) {
                player.replaceMediaItem(player.currentMediaItemIndex, mediaItem.withAuto(false))
            }
            mediaItem?.toSong()?.let(Library::addHistory)
            extendRadio()
            save()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) preloadedFor = null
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
                    player.addMediaItems(page.songs.filter { it.id !in existing }.map { it.toMediaItem(auto = true) })
                    Radio.continuation = page.continuation
                }
            }
            Radio.loading = false
        }
    }

    private fun save() {
        Stats.flush()
        if (!::player.isInitialized) return
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }.filter { it.toSong() != null }
        val songs = items.mapNotNull { it.toSong() }
        QueueStore.update {
            SavedQueue(
                songs = songs,
                auto = items.map { it.isAuto },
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
        player.setMediaItems(
            saved.songs.mapIndexed { index, song -> song.toMediaItem(saved.auto.getOrNull(index) == true) },
            saved.index.coerceIn(0, saved.songs.lastIndex),
            saved.position,
        )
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
