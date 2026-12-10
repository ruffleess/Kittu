package io.github.ruffleess.lyre.data

import kotlinx.serialization.Serializable

enum class ThemeMode { System, Light, Dark }

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val pureBlack: Boolean = false,
    val highQuality: Boolean = true,
    val saveHistory: Boolean = true,
)

object Prefs : JsonStore<Settings>("settings.json", Settings.serializer(), Settings())
