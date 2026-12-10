package io.github.ruffleess.kittu.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavController
import io.github.ruffleess.kittu.innertube.Album
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.Playlist
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.playback.PlayerConnection
import java.net.URLEncoder

val LocalPlayer = staticCompositionLocalOf<PlayerConnection> { error("No player") }
val LocalNavController = staticCompositionLocalOf<NavController> { error("No nav controller") }
val LocalSearchFocus = compositionLocalOf { 0 }

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val LOGIN = "login"
    const val SMART = "smart"
    const val STATS = "stats"
    const val ALBUM = "album/{id}"
    const val PLAYLIST = "playlist/{id}"
    const val ARTIST = "artist/{id}"

    fun album(id: String) = "album/${encode(id)}"
    fun playlist(id: String) = "playlist/${encode(id)}"
    fun artist(id: String) = "artist/${encode(id)}"

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
}

fun NavController.open(item: Item, player: PlayerConnection) {
    when (item) {
        is Song -> player.playRadio(item)
        is Album -> navigate(Routes.album(item.id))
        is Artist -> navigate(Routes.artist(item.id))
        is Playlist -> navigate(Routes.playlist(item.id))
    }
}
