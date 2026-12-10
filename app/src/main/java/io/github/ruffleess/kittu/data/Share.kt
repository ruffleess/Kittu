package io.github.ruffleess.kittu.data

import android.content.Context
import android.content.Intent
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Song

object Share {
    suspend fun link(song: Song, kind: ShareLink = Prefs.state.value.shareLink): String = when (kind) {
        ShareLink.YoutuBe -> "https://youtu.be/${song.id}"
        ShareLink.YouTube -> "https://www.youtube.com/watch?v=${song.id}"
        ShareLink.Music -> "https://music.youtube.com/watch?v=${song.id}"
        ShareLink.MusicTracked -> runCatching { InnerTube.trackedShareUrl(song.id) }.getOrNull()
            ?: "https://music.youtube.com/watch?v=${song.id}"
    }

    suspend fun send(context: Context, song: Song) {
        val url = link(song)
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, url)
            .putExtra(Intent.EXTRA_TITLE, listOfNotNull(song.title, song.artistsText.ifEmpty { null }).joinToString(" · "))
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
