package io.github.ruffleess.lyre.ui.screens

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.lyre.BuildConfig
import io.github.ruffleess.lyre.data.Library
import io.github.ruffleess.lyre.data.Prefs
import io.github.ruffleess.lyre.data.ThemeMode
import io.github.ruffleess.lyre.ui.LocalNavController

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(padding: PaddingValues) {
    val settings by Prefs.state.collectAsStateWithLifecycle()
    val nav = LocalNavController.current
    val context = LocalContext.current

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
            item { Header("Appearance") }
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
            item { Header("Playback") }
            item {
                SwitchRow("High quality audio", "Stream the highest available bitrate", settings.highQuality) { value ->
                    Prefs.update { it.copy(highQuality = value) }
                }
            }
            item { Header("Privacy") }
            item {
                SwitchRow("Save listening history", "Stored only on this device", settings.saveHistory) { value ->
                    Prefs.update { it.copy(saveHistory = value) }
                }
            }
            item {
                ListItem(
                    headlineContent = { Text("Clear listening history") },
                    modifier = Modifier.clickable { Library.clearHistory() },
                )
            }
            item { Header("About") }
            item {
                ListItem(
                    headlineContent = { Text("Lyre ${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("Free software under the GNU GPL v3. No Google services, no accounts, no tracking.") },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text("License") },
                    supportingContent = { Text("GNU General Public License v3.0 or later") },
                    modifier = Modifier.clickable {
                        context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.gnu.org/licenses/gpl-3.0.html".toUri()))
                    },
                )
            }
        }
    }
}
