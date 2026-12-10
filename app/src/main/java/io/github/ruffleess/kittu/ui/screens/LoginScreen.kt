package io.github.ruffleess.kittu.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ruffleess.kittu.data.Account
import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.ui.LocalNavController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F"

private const val CONFIG_SCRIPT =
    "(function(){try{return JSON.stringify({v:ytcfg.get('VISITOR_DATA')||'',d:ytcfg.get('DATASYNC_ID')||''})}catch(e){return '{}'}})()"

fun clearWebSession() {
    CookieManager.getInstance().removeAllCookies(null)
    CookieManager.getInstance().flush()
    WebStorage.getInstance().deleteAllData()
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen() {
    val nav = LocalNavController.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var finishing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { clearWebSession() }
    }

    fun finish(cookie: String, config: String?) {
        if (finishing) return
        finishing = true
        val json = runCatching {
            val decoded = Json.parseToJsonElement(config ?: "\"{}\"")
            val text = (decoded as? JsonPrimitive)?.content ?: "{}"
            Json.parseToJsonElement(text) as JsonObject
        }.getOrNull()
        val visitor = json?.get("v")?.jsonPrimitive?.content?.ifEmpty { null }
        val dataSync = json?.get("d")?.jsonPrimitive?.content?.ifEmpty { null }
        AccountStore.signIn(Account(cookie = cookie, visitorData = visitor, dataSyncId = dataSync))
        scope.launch {
            runCatching { InnerTube.accountInfo() }.onSuccess { (name, email, avatar) ->
                AccountStore.update { state -> state.copy(account = state.account?.copy(name = name, email = email, avatar = avatar)) }
                Actions.message("Signed in${name?.let { " as $it" }.orEmpty()}")
            }.onFailure {
                Actions.message("Signed in")
            }
            clearWebSession()
            nav.popBackStack()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Sign in") },
                navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.Rounded.Close, "Close") } },
            )
        },
    ) { inner ->
        Column(Modifier.padding(inner).fillMaxSize()) {
            Text(
                "Your account stays inside Kittu. Nothing is added to Android's account settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (loading || finishing) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.fillMaxSize()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        clearWebSession()
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = settings.userAgentString.replace("; wv", "")
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    loading = true
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    if (url == null || !url.startsWith("https://music.youtube.com")) return
                                    val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com") ?: return
                                    if (!cookie.contains("SAPISID")) return
                                    view.evaluateJavascript(CONFIG_SCRIPT) { result -> finish(cookie, result) }
                                }
                            }
                            loadUrl(LOGIN_URL)
                        }
                    },
                    onRelease = { it.destroy() },
                )
            }
        }
    }
}
