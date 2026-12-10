package io.github.ruffleess.kittu.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import io.github.ruffleess.kittu.playback.PlayerConnection
import io.github.ruffleess.kittu.playback.PlayerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun rememberPosition(player: PlayerConnection, state: PlayerState, interval: Long = 250): State<Long> {
    val position = remember { mutableLongStateOf(player.position) }
    LaunchedEffect(state.isPlaying, state.current?.id, state.index) {
        position.longValue = player.position
        while (isActive && state.isPlaying) {
            delay(interval)
            position.longValue = player.position
        }
    }
    return position
}
