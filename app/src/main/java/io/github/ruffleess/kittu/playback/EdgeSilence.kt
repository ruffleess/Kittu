package io.github.ruffleess.kittu.playback

import android.content.Context
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor

class EdgeSilenceRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink {
        val silence = SilenceSkippingAudioProcessor(
            MINIMUM_SILENCE_US,
            0.05f,
            MAX_KEPT_SILENCE_US,
            0,
            THRESHOLD,
        )
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain(arrayOf(), silence, SonicAudioProcessor()))
            .build()
    }

    companion object {
        private const val MINIMUM_SILENCE_US = 100_000L
        private const val MAX_KEPT_SILENCE_US = 1_000_000L
        private const val THRESHOLD: Short = 160
    }
}

object EdgeSilence {
    const val HEAD_MS = 3_000L
    const val TAIL_MS = 10_000L

    fun shouldTrim(enabled: Boolean, position: Long, duration: Long): Boolean =
        enabled && duration > 0 && (position < HEAD_MS || duration - position < TAIL_MS)
}
