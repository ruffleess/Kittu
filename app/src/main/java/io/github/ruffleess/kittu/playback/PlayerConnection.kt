package io.github.ruffleess.kittu.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

data class PlayerState(
    val current: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val queue: List<Song> = emptyList(),
    val index: Int = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffle: Boolean = false,
    val duration: Long = 0,
)

class PlayerConnection(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val future = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java)),
    ).buildAsync()

    private var controller: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> get() = _state

    val position: Long get() = controller?.currentPosition ?: 0
    val bufferedPosition: Long get() = controller?.bufferedPosition ?: 0

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    init {
        scope.launch {
            val c = future.await()
            controller = c
            c.addListener(listener)
            refresh()
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).toSong() }
        _state.value = PlayerState(
            current = c.currentMediaItem?.toSong(),
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            queue = queue,
            index = c.currentMediaItemIndex,
            repeatMode = c.repeatMode,
            shuffle = c.shuffleModeEnabled,
            duration = c.duration.takeIf { it > 0 } ?: (c.currentMediaItem?.toSong()?.duration?.times(1000L) ?: 0),
        )
    }

    private fun withController(block: MediaController.() -> Unit) {
        controller?.let(block) ?: scope.launch { future.await().block() }
    }

    fun playSongs(songs: List<Song>, start: Int = 0, shuffle: Boolean = false) = withController {
        if (songs.isEmpty()) return@withController
        Radio.reset()
        shuffleModeEnabled = shuffle
        setMediaItems(songs.map { it.toMediaItem() }, if (shuffle) songs.indices.random() else start.coerceIn(songs.indices), 0)
        prepare()
        play()
    }

    fun playRadio(song: Song) = withController {
        Radio.reset()
        shuffleModeEnabled = false
        setMediaItem(song.toMediaItem())
        prepare()
        play()
        startRadio(song.id, InnerTube.radioId(song.id))
    }

    fun playPlaylistRadio(playlistId: String) {
        Radio.reset()
        scope.launch {
            val page = runCatching { InnerTube.next(null, playlistId) }.getOrNull() ?: return@launch
            withController {
                setMediaItems(page.songs.map { it.toMediaItem() })
                prepare()
                play()
            }
            Radio.playlistId = playlistId
            Radio.continuation = page.continuation
        }
    }

    private fun MediaController.startRadio(videoId: String, playlistId: String) {
        Radio.playlistId = playlistId
        Radio.loading = true
        scope.launch {
            val page = runCatching { InnerTube.next(videoId, playlistId) }.getOrNull()
            Radio.loading = false
            if (page == null || Radio.playlistId != playlistId) return@launch
            val existing = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId }.toSet()
            addMediaItems(page.songs.filter { it.id !in existing }.map { it.toMediaItem() })
            Radio.continuation = page.continuation
        }
    }

    fun playNext(song: Song) = withController {
        if (mediaItemCount == 0) return@withController playRadio(song)
        addMediaItem(currentMediaItemIndex + 1, song.toMediaItem())
    }

    fun playNext(songs: List<Song>) = withController {
        if (mediaItemCount == 0) return@withController playSongs(songs)
        addMediaItems(currentMediaItemIndex + 1, songs.map { it.toMediaItem() })
    }

    fun enqueue(song: Song) = withController {
        if (mediaItemCount == 0) return@withController playRadio(song)
        addMediaItem(song.toMediaItem())
    }

    fun enqueue(songs: List<Song>) = withController {
        if (mediaItemCount == 0) return@withController playSongs(songs)
        addMediaItems(songs.map { it.toMediaItem() })
    }

    fun toggle() = withController {
        if (playbackState == Player.STATE_IDLE) prepare()
        if (playbackState == Player.STATE_ENDED) seekTo(0)
        if (isPlaying) pause() else play()
    }

    fun next() = withController { seekToNext() }
    fun previous() = withController { seekToPrevious() }
    fun seekTo(position: Long) = withController { seekTo(position) }
    fun skipTo(index: Int) = withController { seekTo(index, 0); play() }
    fun remove(index: Int) = withController { removeMediaItem(index) }
    fun move(from: Int, to: Int) = withController { moveMediaItem(from, to) }
    fun clear() = withController { Radio.reset(); clearMediaItems() }

    fun cycleRepeat() = withController {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleShuffle() = withController { shuffleModeEnabled = !shuffleModeEnabled }

    fun release() {
        scope.cancel()
        controller?.removeListener(listener)
        MediaController.releaseFuture(future)
    }
}
