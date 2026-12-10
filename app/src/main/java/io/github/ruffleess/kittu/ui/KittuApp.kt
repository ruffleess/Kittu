package io.github.ruffleess.kittu.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.player.MiniPlayer
import io.github.ruffleess.kittu.ui.player.PlayerScreen
import io.github.ruffleess.kittu.ui.screens.ArtistScreen
import io.github.ruffleess.kittu.ui.screens.CollectionScreen
import io.github.ruffleess.kittu.ui.screens.HomeScreen
import io.github.ruffleess.kittu.ui.screens.LibraryScreen
import io.github.ruffleess.kittu.ui.screens.LoginScreen
import io.github.ruffleess.kittu.ui.screens.SearchScreen
import io.github.ruffleess.kittu.ui.screens.SettingsScreen
import io.github.ruffleess.kittu.ui.screens.SmartDownloadsScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import java.net.URLDecoder

private data class Destination(val route: String, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val destinations = listOf(
    Destination(Routes.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    Destination(Routes.SEARCH, "Search", Icons.Rounded.Search, Icons.Rounded.Search),
    Destination(Routes.LIBRARY, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
)

@Composable
fun KittuApp(links: MutableStateFlow<Uri?>) {
    val nav = rememberNavController()
    val requests = remember { Requests() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Actions.messages.collect { snackbar.showSnackbar(it) } }
    val player = LocalPlayer.current
    val state by player.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val entry by nav.currentBackStackEntryAsState()

    LaunchedEffect(Unit) {
        links.filterNotNull().collect { uri ->
            links.value = null
            val video = uri.getQueryParameter("v")
            val list = uri.getQueryParameter("list")
            val segments = uri.pathSegments
            when {
                video != null -> {
                    val song = runCatching {
                        InnerTube.next(video, InnerTube.radioId(video)).songs.firstOrNull { it.id == video }
                    }.getOrNull()
                    player.playRadio(song ?: Song(video, ""))
                    expanded = true
                }
                list != null -> nav.navigate(Routes.playlist(list))
                segments.firstOrNull() == "browse" && segments.size > 1 -> {
                    val id = segments[1]
                    nav.navigate(if (id.startsWith("MPRE")) Routes.album(id) else Routes.playlist(id))
                }
                segments.firstOrNull() == "channel" && segments.size > 1 -> nav.navigate(Routes.artist(segments[1]))
            }
        }
    }

    BackHandler(expanded) { expanded = false }

    CompositionLocalProvider(LocalNavController provides nav, LocalRequests provides requests) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    Column {
                        MiniPlayer(onExpand = { expanded = true })
                        NavigationBar {
                            destinations.forEach { destination ->
                                val selected = entry?.destination?.routes()?.any { it == destination.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        nav.navigate(destination.route) {
                                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(if (selected) destination.selected else destination.unselected, null) },
                                    label = { Text(destination.label) },
                                )
                            }
                        }
                    }
                },
            ) { inner ->
                val padding = PaddingValues(bottom = inner.calculateBottomPadding())
                NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.fillMaxSize()) {
                    composable(Routes.HOME) { HomeScreen(padding) }
                    composable(Routes.SEARCH) { SearchScreen(padding) }
                    composable(Routes.LIBRARY) { LibraryScreen(padding) }
                    composable(Routes.SETTINGS) { SettingsScreen(padding) }
                    composable(Routes.SMART) { SmartDownloadsScreen(padding) }
                    composable(Routes.LOGIN) { LoginScreen() }
                    composable(Routes.ALBUM) { CollectionScreen(it.decodedId(), padding) }
                    composable(Routes.PLAYLIST) { CollectionScreen(it.decodedId(), padding) }
                    composable(Routes.ARTIST) { ArtistScreen(it.decodedId(), padding) }
                }
            }

            AnimatedVisibility(
                visible = expanded && state.current != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    PlayerScreen(onCollapse = { expanded = false })
                }
            }
            RequestDialogs(requests)
        }
    }
}

private fun NavBackStackEntry.decodedId(): String =
    URLDecoder.decode(arguments?.getString("id").orEmpty(), "UTF-8")

private fun NavDestination.routes(): Sequence<String?> =
    generateSequence(this) { it.parent }.map { it.route }
