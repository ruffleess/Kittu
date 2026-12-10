package io.github.ruffleess.kittu.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.ruffleess.kittu.net.Http
import io.github.ruffleess.kittu.playback.artwork
import okhttp3.Request
import java.io.ByteArrayOutputStream

object Covers {
    private val videoThumb = Regex("https://i\\.ytimg\\.com/vi/([^/]+)/.*")

    private fun get(url: String): ByteArray? = runCatching {
        Http.client.newCall(Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).build()).execute().use { response ->
            if (response.isSuccessful) response.body.bytes() else null
        }
    }.getOrNull()

    fun fetch(url: String?, size: Int = 1200): Picture? {
        val source = artwork(url, size) ?: return null
        val video = videoThumb.matchEntire(source)?.groupValues?.get(1)
        val bytes = video?.let { get("https://i.ytimg.com/vi/$it/maxresdefault.jpg") } ?: get(source) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val side = minOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        val scaled = if (side > size) Bitmap.createScaledBitmap(square, size, size, true) else square
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
        return Picture("image/jpeg", scaled.width, scaled.height, out.toByteArray())
    }
}
