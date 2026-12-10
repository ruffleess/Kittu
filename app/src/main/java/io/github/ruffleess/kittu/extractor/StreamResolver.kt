package io.github.ruffleess.kittu.extractor

import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.net.Http
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

object StreamResolver {
    data class Resolved(val url: String, val mimeType: String?, val bitrate: Int, val headers: Map<String, String>)

    private class Entry(val resolved: Resolved, val time: Long)

    private const val LIFETIME = 4L * 60 * 60 * 1000
    private val cache = ConcurrentHashMap<String, Entry>()

    fun cached(videoId: String): Resolved? = cache[videoId]?.resolved

    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    fun resolve(videoId: String): Resolved {
        cache[videoId]?.takeIf { System.currentTimeMillis() - it.time < LIFETIME }?.let { return it.resolved }
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val candidates = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val original = candidates.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }.ifEmpty { candidates }
        val stream = pick(original) ?: throw IOException("No playable audio stream for $videoId")
        val resolved = Resolved(stream.content, stream.format?.mimeType, stream.averageBitrate, headersFor(stream.content))
        cache[videoId] = Entry(resolved, System.currentTimeMillis())
        return resolved
    }

    private fun pick(streams: List<AudioStream>): AudioStream? =
        if (Prefs.state.value.highQuality) streams.maxByOrNull { it.averageBitrate }
        else streams.filter { it.averageBitrate > 0 }.minByOrNull { it.averageBitrate } ?: streams.firstOrNull()

    fun headersFor(url: String): Map<String, String> =
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(NewPipe.getPreferredLocalization()))
        } else {
            mapOf(
                "User-Agent" to Http.USER_AGENT,
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/",
            )
        }
}
