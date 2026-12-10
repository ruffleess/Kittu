package io.github.ruffleess.kittu.download

import android.content.Context
import io.github.ruffleess.kittu.data.FolderLayout
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.extractor.StreamResolver
import io.github.ruffleess.kittu.innertube.CollectionPage
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

object Downloader {
    private val albums = object : LinkedHashMap<String, CollectionPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CollectionPage>?) = size > 8
    }

    private val yearRegex = Regex("^\\d{4}$")

    suspend fun streams(videoId: String) = withContext(Dispatchers.IO) {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val candidates = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        candidates.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }.ifEmpty { candidates }
    }

    private suspend fun album(id: String): CollectionPage? {
        synchronized(albums) { albums[id] }?.let { return it }
        val page = runCatching { InnerTube.collection(id) }.getOrNull() ?: return null
        synchronized(albums) { albums[id] = page }
        return page
    }

    private suspend fun withAlbum(song: Song): Song {
        if (song.album != null) return song
        val found = runCatching { InnerTube.next(song.id, null).songs.firstOrNull { it.id == song.id } }.getOrNull() ?: return song
        return song.copy(
            album = found.album,
            artists = song.artists.ifEmpty { found.artists },
            thumbnail = if (found.album != null) found.thumbnail ?: song.thumbnail else song.thumbnail,
        )
    }

    private suspend fun trackInfo(task: PendingDownload): Triple<TrackInfo, String?, Song> {
        val song = withAlbum(task.song)
        val artists = song.artists.map { it.name }.ifEmpty { listOf("Unknown artist") }
        val albumRef = song.album ?: return Triple(TrackInfo(song.title, artists, song.title, artists.first(), null, null), song.thumbnail, song)
        val page = album(albumRef.id)
        val index = page?.songs?.indexOfFirst { it.id == song.id }?.takeIf { it >= 0 }
            ?: page?.songs?.indexOfFirst { it.title.equals(song.title, ignoreCase = true) }?.takeIf { it >= 0 }
        val year = page?.subtitle?.split(" • ")?.map { it.trim() }?.lastOrNull { yearRegex.matches(it) }
        val albumArtist = page?.artists?.joinToString(", ") { it.name }?.ifEmpty { null } ?: artists.first()
        val info = TrackInfo(
            title = song.title,
            artists = artists,
            album = page?.title?.ifEmpty { null } ?: albumRef.title,
            albumArtist = albumArtist,
            year = year,
            track = task.track ?: index?.plus(1),
        )
        return Triple(info, page?.thumbnail ?: song.thumbnail, song)
    }

    suspend fun download(context: Context, task: PendingDownload, onProgress: (Float) -> Unit): DownloadedSong = withContext(Dispatchers.IO) {
        val settings = Prefs.state.value
        val stream = Formats.pick(streams(task.song.id), task.itag) ?: throw IOException("No downloadable audio stream")
        val format = Formats.of(stream)
        val (info, coverUrl, song) = trackInfo(task)
        val work = File(context.cacheDir, "downloads").apply { mkdirs() }
        val raw = File(work, "${task.song.id}.part")
        val output = File(work, "${task.song.id}.${format.extension}")
        try {
            fetch(stream.content, raw, onProgress)
            val cover = if (settings.embedMetadata || settings.coverFile) Covers.fetch(coverUrl) else null
            val extension = if (format.isOpus) {
                val ok = runCatching {
                    val webm = WebmOpus.parse(raw.readBytes())
                    val comments = if (settings.embedMetadata) buildList {
                        add("TITLE" to info.title)
                        info.artists.forEach { add("ARTIST" to it) }
                        add("ALBUM" to info.album)
                        add("ALBUMARTIST" to info.albumArtist)
                        info.track?.let { add("TRACKNUMBER" to it.toString()) }
                        info.year?.let { add("DATE" to it) }
                        add("COMMENT" to "https://music.youtube.com/watch?v=${task.song.id}")
                    } else emptyList()
                    output.outputStream().buffered().use { OggOpusWriter(it).write(webm, comments, cover.takeIf { settings.embedMetadata }) }
                }.isSuccess
                if (ok) "opus" else {
                    raw.copyTo(output, overwrite = true)
                    "webm"
                }
            } else {
                raw.copyTo(output, overwrite = true)
                "m4a"
            }
            coroutineContext.ensureActive()
            val (dirs, name) = Storage.path(info, extension, settings.folderLayout)
            val uri = output.inputStream().use { Storage.write(context, dirs, name, it) } ?: throw IOException("Could not save file")
            if (settings.coverFile && cover != null && dirs.isNotEmpty() && settings.folderLayout != FolderLayout.ArtistTrack) {
                runCatching { Storage.write(context, dirs, "cover.jpg", cover.data.inputStream(), overwrite = false) }
            }
            DownloadedSong(
                song = song,
                uri = uri,
                itag = format.itag,
                codec = format.codec,
                bitrate = format.bitrate,
                sampleRate = format.sampleRate,
                size = output.length(),
                time = System.currentTimeMillis(),
                auto = task.auto,
            )
        } finally {
            raw.delete()
            output.delete()
        }
    }

    private const val CHUNK = 4L * 1024 * 1024

    private suspend fun fetch(url: String, target: File, onProgress: (Float) -> Unit) {
        var total = -1L
        var read = 0L
        var reported = 0L
        val buffer = ByteArray(64 * 1024)
        target.outputStream().buffered().use { out ->
            while (total < 0 || read < total) {
                val end = read + CHUNK - 1
                val request = Request.Builder().url(url).header("Range", "bytes=$read-$end").also { builder ->
                    StreamResolver.headersFor(url).forEach { (key, value) -> builder.header(key, value) }
                }.build()
                val before = read
                Http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    if (total < 0) {
                        total = response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                            ?: if (response.code == 200) response.body.contentLength() else -1L
                    }
                    response.body.byteStream().use { input ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            read += count
                            if (total > 0 && read - reported > 256 * 1024) {
                                reported = read
                                onProgress(read.toFloat() / total)
                            }
                        }
                    }
                    if (response.code == 200) total = read
                }
                if (read == before) throw IOException("Download stalled")
                if (total <= 0) total = read
            }
        }
    }
}
