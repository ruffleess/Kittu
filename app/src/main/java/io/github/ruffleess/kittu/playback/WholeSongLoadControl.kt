package io.github.ruffleess.kittu.playback

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl

class WholeSongLoadControl : DefaultLoadControl() {

    private val period = Timeline.Period()

    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        if (getAllocator(parameters.playerId).totalBytesAllocated >= MAX_BYTES) return false
        val timeline = parameters.timeline
        val uid = parameters.mediaPeriodId.periodUid
        val duration = if (timeline.isEmpty || timeline.getIndexOfPeriod(uid) == C.INDEX_UNSET) C.TIME_UNSET
        else timeline.getPeriodByUid(uid, period).durationUs
        if (duration == C.TIME_UNSET || duration <= 0) return super.shouldContinueLoading(parameters)
        val remaining = (duration - parameters.playbackPositionUs).coerceAtLeast(0)
        return parameters.bufferedDurationUs < remaining + NEXT_SONG_US
    }

    companion object {
        private const val MAX_BYTES = 48 * 1024 * 1024
        private const val NEXT_SONG_US = 10_000_000L
    }
}
