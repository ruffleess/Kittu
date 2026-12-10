package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.data.SmartSettings
import io.github.ruffleess.kittu.download.Downloads
import io.github.ruffleess.kittu.download.SmartDownloads
import io.github.ruffleess.kittu.ui.LocalNavController

private val thresholds = listOf(0, 2, 3, 5, 8, 10, 15, 20)
private val storage = listOf(512, 1024, 2048, 4096, 8192, 16384, 32768, 0)
private val ages = listOf(0, 7, 14, 30, 60, 90, 180)

private fun storageLabel(mb: Int) = when {
    mb == 0 -> "No limit"
    mb >= 1024 -> "${mb / 1024} GB"
    else -> "$mb MB"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartDownloadsScreen(padding: PaddingValues) {
    val settings by Prefs.state.collectAsStateWithLifecycle()
    val smart = settings.smart
    val nav = LocalNavController.current
    var dialog by remember { mutableStateOf<String?>(null) }

    fun edit(transform: (SmartSettings) -> SmartSettings) {
        Prefs.update { it.copy(smart = transform(it.smart)) }
        Downloads.kick()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Smart downloads") },
                navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { inner ->
        LazyColumn(
            contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Text(
                    "Kittu can keep the music you actually listen to available offline. Smart downloads use your download format and folder, run in the background and never remove songs you downloaded yourself.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            item { SwitchRow("Smart downloads", null, smart.enabled) { value -> edit { it.copy(enabled = value) } } }
            item { SettingsHeader("What to download") }
            item {
                ClickRow(
                    "Songs you keep coming back to",
                    if (smart.playThreshold == 0) "Off" else "After ${smart.playThreshold} plays (a play counts after 30 seconds or half the song)",
                ) { dialog = "plays" }
            }
            item { SwitchRow("Liked songs", "Download songs when you like them", smart.liked, smart.enabled) { value -> edit { it.copy(liked = value) } } }
            item {
                SwitchRow("Saved albums and playlists", "Download them when saved and keep them in sync", smart.savedCollections, smart.enabled) { value ->
                    edit { it.copy(savedCollections = value) }
                }
            }
            item { SettingsHeader("Limits") }
            item { SwitchRow("Wi-Fi only", "Wait for an unmetered network", smart.wifiOnly, smart.enabled) { value -> edit { it.copy(wifiOnly = value) } } }
            item {
                ClickRow("Storage limit", storageLabel(smart.maxStorageMb) + ". When full, the smart downloads you played least recently make room.") { dialog = "storage" }
            }
            item {
                ClickRow(
                    "Remove unplayed songs",
                    if (smart.removeAfterDays == 0) "Never" else "Smart downloads not played for ${smart.removeAfterDays} days",
                ) { dialog = "age" }
            }
            item {
                FilledTonalButton(
                    onClick = {
                        SmartDownloads.syncNow()
                        Actions.message("Checking your library for smart downloads")
                    },
                    enabled = smart.enabled,
                    modifier = Modifier.padding(16.dp),
                ) { Text("Run now") }
            }
        }
    }

    when (dialog) {
        "plays" -> ChoiceDialog(
            "Download after", thresholds, smart.playThreshold,
            label = { if (it == 0) "Off" else "$it plays" },
            onDismiss = { dialog = null },
        ) { value -> edit { it.copy(playThreshold = value) } }
        "storage" -> ChoiceDialog(
            "Storage limit", storage, smart.maxStorageMb,
            label = ::storageLabel,
            onDismiss = { dialog = null },
        ) { value -> edit { it.copy(maxStorageMb = value) } }
        "age" -> ChoiceDialog(
            "Remove unplayed after", ages, smart.removeAfterDays,
            label = { if (it == 0) "Never" else "$it days" },
            onDismiss = { dialog = null },
        ) { value -> edit { it.copy(removeAfterDays = value) } }
    }
}
