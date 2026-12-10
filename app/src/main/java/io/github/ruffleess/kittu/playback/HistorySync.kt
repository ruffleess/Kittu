package io.github.ruffleess.kittu.playback

import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.innertube.InnerTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager

object HistorySync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val CPN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    val enabled: Boolean get() = AccountStore.signedIn && Prefs.state.value.syncHistory

    private fun cpn() = (1..16).map { CPN_ALPHABET.random() }.joinToString("")

    private fun music(url: String) = url.replace("https://s.youtube.com", "https://music.youtube.com")

    fun report(videoId: String, playedSeconds: Int, lengthSeconds: Int) {
        if (!enabled) return
        scope.launch {
            runCatching {
                val sts = runCatching { YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }.getOrNull()
                val tracking = InnerTube.tracking(videoId, sts)
                val cpn = cpn()
                tracking.playback?.let { InnerTube.authedGet(music(it) + "&ver=2&c=WEB_REMIX&cpn=$cpn") }
                tracking.watchtime?.let {
                    InnerTube.authedGet(
                        music(it) + "&ver=2&c=WEB_REMIX&cpn=$cpn&st=0&et=$playedSeconds&cmt=$playedSeconds&len=$lengthSeconds&state=playing"
                    )
                }
            }
        }
    }
}
