package io.github.ruffleess.kittu.innertube

import io.github.ruffleess.kittu.BuildConfig
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class LyricLine(val time: Long, val text: String)

data class SongLyrics(val lines: List<LyricLine>?, val plain: String?, val source: String) {
    val synced: Boolean get() = !lines.isNullOrEmpty()
}

object Lyrics {
    private const val LRCLIB = "https://lrclib.net/api/"
    private val AGENT = "Kittu/${BuildConfig.VERSION_NAME}"
    private val cache = ConcurrentHashMap<String, SongLyrics>()
    private val stamp = Regex("\\[(\\d+):(\\d{1,2})(?:[.:](\\d{1,3}))?]")

    suspend fun get(song: Song, durationMs: Long): SongLyrics? {
        cache[song.id]?.let { return it }
        val found = (if (Prefs.state.value.syncedLyrics) runCatching { lrclib(song, durationMs) }.getOrNull() else null)
            ?: runCatching { youtube(song) }.getOrNull()
        found?.let { cache[song.id] = it }
        return found
    }

    private suspend fun youtube(song: Song): SongLyrics? {
        val id = InnerTube.next(song.id, null).lyricsId ?: return null
        val text = InnerTube.lyrics(id) ?: return null
        return SongLyrics(null, text, "YouTube Music")
    }

    private suspend fun lrclib(song: Song, durationMs: Long): SongLyrics? = withContext(Dispatchers.IO) {
        val artist = song.artists.firstOrNull()?.name ?: return@withContext null
        val seconds = (durationMs / 1000).takeIf { it > 0 } ?: song.duration?.toLong()
        val exact = seconds?.let {
            request("get") {
                addQueryParameter("track_name", song.title)
                addQueryParameter("artist_name", artist)
                song.album?.title?.let { album -> addQueryParameter("album_name", album) }
                addQueryParameter("duration", it.toString())
            }
        }
        val pick = exact?.takeIf { it.has("syncedLyrics") || it.has("plainLyrics") } ?: request("search") {
            addQueryParameter("track_name", song.title)
            addQueryParameter("artist_name", artist)
        }?.let { results ->
            (results as? kotlinx.serialization.json.JsonArray).orEmpty()
                .filter { seconds == null || abs((it.at("duration").str?.toDoubleOrNull() ?: 0.0) - seconds) <= 3 }
                .sortedByDescending { it.has("syncedLyrics") }
                .firstOrNull()
        } ?: return@withContext null
        val synced = pick.at("syncedLyrics").str?.let(::parse)?.takeIf { it.isNotEmpty() }
        val plain = pick.at("plainLyrics").str?.takeIf { it.isNotBlank() }
        if (synced == null && plain == null) null else SongLyrics(synced, plain, "LRCLIB")
    }

    private fun JsonElement.has(key: String) = !at(key).str.isNullOrBlank()

    private fun request(path: String, query: okhttp3.HttpUrl.Builder.() -> Unit): JsonElement? {
        val url = (LRCLIB + path).toHttpUrl().newBuilder().apply(query).build()
        return Http.client.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { response ->
            if (!response.isSuccessful) null else Json.parseToJsonElement(response.body.string())
        }
    }

    fun parse(lrc: String): List<LyricLine> = lrc.lines().flatMap { line ->
        val stamps = stamp.findAll(line).toList()
        if (stamps.isEmpty()) return@flatMap emptyList()
        val text = line.substring(stamps.last().range.last + 1).trim()
        stamps.map { match ->
            val (minutes, secs, fraction) = match.destructured
            val millis = when (fraction.length) {
                0 -> 0
                1 -> fraction.toInt() * 100
                2 -> fraction.toInt() * 10
                else -> fraction.take(3).toInt()
            }
            LyricLine(minutes.toLong() * 60_000 + secs.toLong() * 1000 + millis, text)
        }
    }.sortedBy { it.time }
}
