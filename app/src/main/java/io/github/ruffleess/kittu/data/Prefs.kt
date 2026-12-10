package io.github.ruffleess.kittu.data

import kotlinx.serialization.Serializable

enum class ThemeMode { System, Light, Dark }

enum class FolderLayout(val label: String, val example: String) {
    ArtistAlbum("Artist / Album / Track", "Daft Punk/Discovery/01 - One More Time.opus"),
    ArtistAlbumYear("Artist / Album (Year) / Track", "Daft Punk/Discovery (2001)/01 - One More Time.opus"),
    ArtistTrack("Artist / Track", "Daft Punk/Daft Punk - One More Time.opus"),
    Flat("Flat", "Daft Punk - One More Time.opus"),
}

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val pureBlack: Boolean = false,
    val highQuality: Boolean = true,
    val audioOffload: Boolean = false,
    val saveHistory: Boolean = true,
    val syncHistory: Boolean = false,
    val downloadItag: Int = 251,
    val downloadDir: String? = null,
    val folderLayout: FolderLayout = FolderLayout.ArtistAlbum,
    val embedMetadata: Boolean = true,
    val coverFile: Boolean = true,
    val smart: SmartSettings = SmartSettings(),
)

@Serializable
data class SmartSettings(
    val enabled: Boolean = false,
    val playThreshold: Int = 5,
    val liked: Boolean = false,
    val savedCollections: Boolean = false,
    val wifiOnly: Boolean = true,
    val maxStorageMb: Int = 2048,
    val removeAfterDays: Int = 0,
)

object Prefs : JsonStore<Settings>("settings.json", Settings.serializer(), Settings())
