package io.github.ruffleess.lyre

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.lyre.data.Prefs
import io.github.ruffleess.lyre.playback.PlayerConnection
import io.github.ruffleess.lyre.ui.LocalPlayer
import io.github.ruffleess.lyre.ui.LyreApp
import io.github.ruffleess.lyre.ui.theme.LyreTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private lateinit var player: PlayerConnection
    private val links = MutableStateFlow<Uri?>(null)
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        player = PlayerConnection(this)
        if (savedInstanceState == null) handle(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val settings by Prefs.state.collectAsStateWithLifecycle()
            LyreTheme(settings) {
                CompositionLocalProvider(LocalPlayer provides player) {
                    LyreApp(links)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) links.value = intent.data
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}
