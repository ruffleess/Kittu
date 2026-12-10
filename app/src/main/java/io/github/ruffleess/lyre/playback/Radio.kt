package io.github.ruffleess.lyre.playback

object Radio {
    @Volatile
    var playlistId: String? = null

    @Volatile
    var continuation: String? = null

    @Volatile
    var loading: Boolean = false

    fun reset() {
        playlistId = null
        continuation = null
        loading = false
    }
}
