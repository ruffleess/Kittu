package io.github.ruffleess.kittu.download

import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream

data class AudioFormat(
    val itag: Int,
    val codec: String,
    val bitrate: Int,
    val sampleRate: Int,
    val channels: Int,
    val size: Long? = null,
) {
    val isOpus: Boolean get() = codec.startsWith("Opus")
    val extension: String get() = if (isOpus) "opus" else "m4a"

    val title: String get() = "$codec ${bitrate} kbps"

    val details: String
        get() = listOfNotNull(
            "%.1f kHz".format(sampleRate / 1000.0).replace(".0 kHz", " kHz"),
            when (channels) {
                1 -> "mono"
                2 -> "stereo"
                0 -> null
                else -> "$channels channels"
            },
            ".$extension",
            size?.takeIf { it > 0 }?.let { "%.1f MB".format(it / 1_048_576.0) },
        ).joinToString(" · ")
}

object Formats {
    const val ASK = 0

    val known = listOf(
        AudioFormat(251, "Opus", 160, 48000, 2),
        AudioFormat(250, "Opus", 70, 48000, 2),
        AudioFormat(249, "Opus", 50, 48000, 2),
        AudioFormat(140, "AAC-LC", 128, 44100, 2),
        AudioFormat(139, "HE-AAC", 48, 22050, 2),
    )

    fun of(stream: AudioStream): AudioFormat {
        val item = stream.itagItem
        val opus = stream.format == MediaFormat.WEBMA_OPUS || stream.format == MediaFormat.OPUS || stream.codec?.contains("opus") == true
        val codec = when {
            opus -> "Opus"
            stream.itag == 139 -> "HE-AAC"
            else -> "AAC-LC"
        }
        val bitrate = (stream.averageBitrate.takeIf { it > 0 } ?: (stream.bitrate / 1000)).coerceAtLeast(0)
        return AudioFormat(
            itag = stream.itag,
            codec = codec,
            bitrate = bitrate,
            sampleRate = item?.sampleRate?.takeIf { it > 0 } ?: if (opus) 48000 else 44100,
            channels = item?.audioChannels?.takeIf { it > 0 } ?: 2,
            size = item?.contentLength?.takeIf { it > 0 },
        )
    }

    fun pick(streams: List<AudioStream>, itag: Int): AudioStream? {
        streams.firstOrNull { it.itag == itag }?.let { return it }
        val target = known.firstOrNull { it.itag == itag } ?: known.first()
        val sameCodec = streams.filter { of(it).isOpus == target.isOpus }
        val pool = sameCodec.ifEmpty { streams }
        return pool.filter { of(it).bitrate <= target.bitrate + 8 }.maxByOrNull { of(it).bitrate }
            ?: pool.minByOrNull { of(it).bitrate }
    }

    fun label(itag: Int): String =
        if (itag == ASK) "Ask every time" else known.firstOrNull { it.itag == itag }?.let { "${it.title} · ${it.details}" } ?: "itag $itag"
}
