package io.github.ruffleess.kittu.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.BuildConfig
import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.FolderLayout
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.data.ShareLink
import io.github.ruffleess.kittu.data.ThemeMode
import io.github.ruffleess.kittu.download.Formats
import io.github.ruffleess.kittu.download.Storage
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.components.Thumbnail

@Composable
fun SettingsHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
        modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) },
    )
}

@Composable
fun ClickRow(title: String, summary: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    detail: (T) -> String? = { null },
    note: String? = null,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == selected) { onSelect(option); onDismiss() }
                            .padding(vertical = 6.dp),
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(label(option), style = MaterialTheme.typography.bodyLarge)
                            detail(option)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                note?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(padding: PaddingValues) {
    val settings by Prefs.state.collectAsStateWithLifecycle()
    val accountState by AccountStore.state.collectAsStateWithLifecycle()
    val account = accountState.account
    val nav = LocalNavController.current
    val context = LocalContext.current
    var formatDialog by remember { mutableStateOf(false) }
    var preloadDialog by remember { mutableStateOf(false) }
    var amountDialog by remember { mutableStateOf(false) }
    var shareDialog by remember { mutableStateOf(false) }
    var layoutDialog by remember { mutableStateOf(false) }
    var signOutDialog by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            Prefs.update { it.copy(downloadDir = uri.toString()) }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { SettingsHeader("Account") }
            if (account == null) {
                item {
                    ListItem(
                        leadingContent = { Icon(Icons.Rounded.AccountCircle, null, Modifier.size(40.dp)) },
                        headlineContent = { Text("Sign in to YouTube Music") },
                        supportingContent = { Text("Personal home, library, likes and playlists. Your account stays inside Kittu and is never added to Android's account settings.") },
                        modifier = Modifier.clickable { nav.navigate(Routes.LOGIN) },
                    )
                }
            } else {
                item {
                    ListItem(
                        leadingContent = {
                            if (account.avatar != null) Thumbnail(account.avatar, Modifier.size(40.dp), CircleShape, 120)
                            else Icon(Icons.Rounded.AccountCircle, null, Modifier.size(40.dp))
                        },
                        headlineContent = { Text(account.name ?: "Signed in") },
                        supportingContent = account.email?.let { { Text(it) } },
                        trailingContent = { TextButton(onClick = { signOutDialog = true }) { Text("Sign out") } },
                    )
                }
                item {
                    SwitchRow(
                        "Send listening activity to Google",
                        "Lets YouTube Music use what you play here for your history, recommendations and year-end Recap",
                        settings.syncHistory,
                    ) { value -> Prefs.update { it.copy(syncHistory = value) } }
                }
            }

            item { SettingsHeader("Appearance") }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.theme == mode,
                            onClick = { Prefs.update { it.copy(theme = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                        ) { Text(mode.name) }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item {
                    SwitchRow("Material You", "Use colors from your wallpaper", settings.dynamicColor) { value ->
                        Prefs.update { it.copy(dynamicColor = value) }
                    }
                }
            }
            item {
                SwitchRow("Pure black", "Use a black background in dark theme", settings.pureBlack) { value ->
                    Prefs.update { it.copy(pureBlack = value) }
                }
            }

            item { SettingsHeader("Playback") }
            item {
                SwitchRow("High quality streaming", "Stream the highest available bitrate instead of saving data", settings.highQuality) { value ->
                    Prefs.update { it.copy(highQuality = value) }
                }
            }
            item {
                SwitchRow(
                    "Audio offload",
                    "Let dedicated audio hardware decode music while the screen is off to save battery. Only used when your device supports it for the current format.",
                    settings.audioOffload,
                ) { value -> Prefs.update { it.copy(audioOffload = value) } }
            }
            item {
                SwitchRow(
                    "Smooth song transitions",
                    "Skip the silence at the end and start of songs so the next one starts right away. Quiet parts in the middle of songs are left alone. Not used with audio offload.",
                    settings.gapless,
                ) { value -> Prefs.update { it.copy(gapless = value) } }
            }
            item {
                ClickRow(
                    "Preload upcoming songs",
                    if (settings.preloadCount == 0) "Off. Only the playing song is loaded" else "Next ${settings.preloadCount} ${if (settings.preloadCount == 1) "song" else "songs"}, after the playing song has fully loaded",
                ) { preloadDialog = true }
            }
            item {
                ClickRow("Preload amount per song", preloadLabel(settings.preloadKb)) { amountDialog = true }
            }
            item {
                SwitchRow(
                    "Split player on large screens",
                    "On foldables and tablets the player takes one half and lyrics, queue or comments open in the other",
                    settings.splitPlayer,
                ) { value -> Prefs.update { it.copy(splitPlayer = value) } }
            }
            item {
                SwitchRow(
                    "Album art background",
                    "Show the album art behind the player controls. You can also long press the album art in the player",
                    settings.artBackground,
                ) { value -> Prefs.update { it.copy(artBackground = value) } }
            }
            item {
                SwitchRow(
                    "Synced lyrics",
                    "Fetch time synced lyrics from LRCLIB, an open lyrics database. Sends the song title, artist, album and length to lrclib.net",
                    settings.syncedLyrics,
                ) { value -> Prefs.update { it.copy(syncedLyrics = value) } }
            }
            item { ClickRow("Share links", "${settings.shareLink.label}: ${settings.shareLink.example}") { shareDialog = true } }

            item { SettingsHeader("Downloads") }
            item { ClickRow("Download format", Formats.label(settings.downloadItag)) { formatDialog = true } }
            item {
                ClickRow("Download folder", Storage.describe(context, settings.downloadDir)) { folderPicker.launch(null) }
            }
            if (settings.downloadDir != null) {
                item {
                    ClickRow("Use app folder instead", "Stop using the chosen folder for new downloads") {
                        Prefs.update { it.copy(downloadDir = null) }
                    }
                }
            }
            item { ClickRow("Folder layout", settings.folderLayout.example) { layoutDialog = true } }
            item {
                SwitchRow("Tag files", "Embed title, artists, album, track number, year and cover art in Opus files", settings.embedMetadata) { value ->
                    Prefs.update { it.copy(embedMetadata = value) }
                }
            }
            item {
                SwitchRow("Save cover.jpg", "Write album art next to the songs for Jellyfin, Plex and Kodi", settings.coverFile) { value ->
                    Prefs.update { it.copy(coverFile = value) }
                }
            }
            item {
                ListItem(
                    headlineContent = { Text("Smart downloads") },
                    supportingContent = { Text(if (settings.smart.enabled) "On" else "Off") },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable { nav.navigate(Routes.SMART) },
                )
            }

            item { SettingsHeader("Privacy") }
            item {
                SwitchRow("Save listening history on this device", null, settings.saveHistory) { value ->
                    Prefs.update { it.copy(saveHistory = value) }
                }
            }
            item { ClickRow("Clear local listening history", null) { Library.clearHistory() } }

            item { SettingsHeader("About") }
            item {
                ListItem(
                    headlineContent = { Text("Kittu ${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("Free software under the GNU GPL v3. No Google Play Services, no trackers. Inspired by umihi-music.") },
                )
            }
            item {
                ClickRow("License", "GNU General Public License v3.0 or later") {
                    context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.gnu.org/licenses/gpl-3.0.html".toUri()))
                }
            }
        }
    }

    if (preloadDialog) {
        ChoiceDialog(
            title = "Preload upcoming songs",
            options = (0..5).toList(),
            selected = settings.preloadCount,
            label = { count -> if (count == 0) "Off" else "$count ${if (count == 1) "song" else "songs"}" },
            note = "Starts once the playing song is fully loaded so it always comes first",
            onDismiss = { preloadDialog = false },
        ) { count ->
            Prefs.update { it.copy(preloadCount = count) }
            preloadDialog = false
        }
    }

    if (amountDialog) {
        ChoiceDialog(
            title = "Preload amount per song",
            options = listOf(256, 512, 1024, 2048, 4096, 0),
            selected = settings.preloadKb,
            label = ::preloadLabel,
            detail = { kb -> if (kb == 0) "Uses the most data" else "About ${kb * 8 / 160} seconds at 160 kbps" },
            onDismiss = { amountDialog = false },
        ) { kb ->
            Prefs.update { it.copy(preloadKb = kb) }
            amountDialog = false
        }
    }

    if (shareDialog) {
        ChoiceDialog(
            title = "Share links",
            options = ShareLink.entries.toList(),
            selected = settings.shareLink,
            label = { it.label },
            detail = { it.example },
            note = "Links from YouTube Music's own share menu carry a tracking code. The other options are clean links.",
            onDismiss = { shareDialog = false },
        ) { kind ->
            Prefs.update { it.copy(shareLink = kind) }
            shareDialog = false
        }
    }

    if (formatDialog) {
        ChoiceDialog(
            title = "Download format",
            options = listOf(Formats.ASK) + Formats.known.map { it.itag },
            selected = settings.downloadItag,
            label = { itag -> if (itag == Formats.ASK) "Ask every time" else Formats.known.first { it.itag == itag }.title },
            detail = { itag ->
                if (itag == Formats.ASK) "Pick from the exact streams available for each song"
                else Formats.known.first { it.itag == itag }.details
            },
            note = "YouTube Music has no lossless (FLAC) audio. Opus at 160 kbps is the best quality available. Files are saved exactly as streamed, without re-encoding.",
            onDismiss = { formatDialog = false },
        ) { itag -> Prefs.update { it.copy(downloadItag = itag) } }
    }
    if (layoutDialog) {
        ChoiceDialog(
            title = "Folder layout",
            options = FolderLayout.entries,
            selected = settings.folderLayout,
            label = { it.label },
            detail = { it.example },
            note = "Artist / Album / Track is the layout Jellyfin, Plex and Kodi expect.",
            onDismiss = { layoutDialog = false },
        ) { layout -> Prefs.update { it.copy(folderLayout = layout) } }
    }
    if (signOutDialog) {
        AlertDialog(
            onDismissRequest = { signOutDialog = false },
            title = { Text("Sign out?") },
            text = { Text("Your downloads and on-device library stay. Kittu forgets the account and its cookies.") },
            confirmButton = {
                TextButton(onClick = {
                    signOutDialog = false
                    AccountStore.signOut()
                    clearWebSession()
                    Actions.message("Signed out")
                }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { signOutDialog = false }) { Text("Cancel") } },
        )
    }
}

private fun preloadLabel(kb: Int): String = when {
    kb == 0 -> "Whole song"
    kb >= 1024 -> "${kb / 1024} MB"
    else -> "$kb KB"
}
