package io.github.ruffleess.kittu.ui

import android.net.Uri
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.ui.player.MiniPlayer
import io.github.ruffleess.kittu.ui.player.PanelPane
import io.github.ruffleess.kittu.ui.player.PlayerPanel
import io.github.ruffleess.kittu.ui.player.PlayerScreen
import io.github.ruffleess.kittu.ui.player.rememberArtColors
import io.github.ruffleess.kittu.ui.screens.ArtistScreen
import io.github.ruffleess.kittu.ui.screens.CollectionScreen
import io.github.ruffleess.kittu.ui.screens.HomeScreen
import io.github.ruffleess.kittu.ui.screens.LibraryScreen
import io.github.ruffleess.kittu.ui.screens.LoginScreen
import io.github.ruffleess.kittu.ui.screens.SearchScreen
import io.github.ruffleess.kittu.ui.screens.SettingsScreen
import io.github.ruffleess.kittu.ui.screens.SmartDownloadsScreen
import io.github.ruffleess.kittu.ui.screens.StatsScreen
import io.github.ruffleess.kittu.ui.theme.isDark
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import java.net.URLDecoder

enum class Tab(val route: String, val label: String, val selected: ImageVector, val unselected: ImageVector) {
    Home(Routes.HOME, "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    Search(Routes.SEARCH, "Search", Icons.Rounded.Search, Icons.Rounded.Search),
    Library(Routes.LIBRARY, "Library", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
}

private class Panes(left: Tab, right: Tab, focused: Int) {
    var left by mutableStateOf(left)
    var right by mutableStateOf(right)
    var focused by mutableIntStateOf(focused)
    var searchFocus by mutableIntStateOf(0)

    operator fun get(index: Int) = if (index == 0) left else right

    val current: Tab get() = this[focused]

    fun select(tab: Tab, controllers: Map<Tab, NavHostController>) {
        if (tab == Tab.Search) searchFocus++
        when (tab) {
            current -> controllers.getValue(tab).popBackStack(tab.route, inclusive = false)
            this[1 - focused] -> {
                val previous = left
                left = right
                right = previous
            }
            else -> if (focused == 0) left = tab else right = tab
        }
    }
}

@Composable
fun KittuApp(links: MutableStateFlow<Uri?>) {
    val controllers = Tab.entries.associateWith { rememberNavController() }
    var left by rememberSaveable { mutableStateOf(Tab.Home) }
    var right by rememberSaveable { mutableStateOf(Tab.Search) }
    var focusedIndex by rememberSaveable { mutableIntStateOf(0) }
    val panes = remember { Panes(left, right, focusedIndex) }
    LaunchedEffect(panes.left, panes.right, panes.focused) {
        left = panes.left
        right = panes.right
        focusedIndex = panes.focused
    }

    val requests = remember { Requests() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Actions.messages.collect { snackbar.showSnackbar(it) } }
    val player = LocalPlayer.current
    val state by player.state.collectAsStateWithLifecycle()
    val settings by Prefs.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var panel by rememberSaveable { mutableStateOf<PlayerPanel?>(null) }
    val artColors = rememberArtColors(state.current?.thumbnail, isDark(settings))
    val focusedNav = controllers.getValue(panes.current)

    val stacks = Tab.entries.associateWith { controllers.getValue(it).currentBackStackEntryAsState() }
    val canPop = stacks.getValue(panes.current).value?.let { controllers.getValue(panes.current).previousBackStackEntry != null } == true

    LaunchedEffect(Unit) {
        links.filterNotNull().collect { uri ->
            links.value = null
            val nav = controllers.getValue(panes.current)
            val video = uri.getQueryParameter("v") ?: uri.takeIf { it.host == "youtu.be" }?.lastPathSegment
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

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val twoPane = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxWidth >= maxHeight * 0.75f)
        val split = twoPane && settings.splitPlayer
        val showPlayer = expanded && state.current != null

        BackHandler(enabled = !showPlayer && (canPop || (!twoPane && panes.current != Tab.Home))) {
            if (canPop) focusedNav.popBackStack() else panes.select(Tab.Home, controllers)
        }
        BackHandler(enabled = showPlayer) {
            if (panel != null) panel = null else expanded = false
        }

        val visible = if (twoPane) listOf(panes.left, panes.right) else listOf(panes.current)
        val visited = remember { mutableStateListOf<Tab>() }
        visible.forEach { if (it !in visited) visited.add(it) }

        CompositionLocalProvider(
            LocalRequests provides requests,
            LocalNavController provides focusedNav,
            LocalSearchFocus provides panes.searchFocus,
        ) {
            val content: @Composable (Modifier) -> Unit = { modifier ->
                PaneLayout(
                    visible = visible,
                    visited = visited,
                    focused = if (twoPane) panes.current else null,
                    onFocus = { tab -> if (twoPane) panes.focused = if (panes.left == tab) 0 else 1 },
                    modifier = modifier,
                ) { tab -> TabHost(tab, controllers.getValue(tab)) }
            }
            if (twoPane) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        content(Modifier.fillMaxSize())
                        if (split) {
                            Row(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    SlideIn(visible = showPlayer, fromStart = true) {
                                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))) {
                                            PlayerScreen(artColors, true, panel, { panel = it }, onCollapse = { expanded = false })
                                        }
                                    }
                                }
                                Spacer(Modifier.width(PANE_GAP))
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    var lastPanel by remember { mutableStateOf(panel) }
                                    if (panel != null) lastPanel = panel
                                    SlideIn(visible = showPlayer && panel != null, fromStart = false) {
                                        lastPanel?.let { shown ->
                                            PanelPane(
                                                artColors,
                                                shown,
                                                { panel = it },
                                                Modifier.fillMaxSize().clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (!(split && showPlayer)) MiniPlayer(onExpand = { expanded = true })
                    NavigationBar {
                        Tab.entries.forEach { tab ->
                            val shown = tab == panes.left || tab == panes.right
                            NavigationBarItem(
                                selected = shown,
                                onClick = { panes.select(tab, controllers) },
                                icon = { Icon(if (shown) tab.selected else tab.unselected, null) },
                                label = {
                                    Text(
                                        tab.label,
                                        color = if (tab == panes.current) MaterialTheme.colorScheme.primary else Color.Unspecified,
                                        fontWeight = if (tab == panes.current) FontWeight.Bold else null,
                                    )
                                },
                            )
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    content(Modifier.weight(1f).fillMaxWidth())
                    MiniPlayer(onExpand = { expanded = true })
                    NavigationBar {
                        Tab.entries.forEach { tab ->
                            val selected = tab == panes.current
                            NavigationBarItem(
                                selected = selected,
                                onClick = { panes.select(tab, controllers) },
                                icon = { Icon(if (selected) tab.selected else tab.unselected, null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            }

            if (!split) {
                AnimatedVisibility(
                    visible = showPlayer,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        PlayerScreen(artColors, false, panel, { panel = it }, onCollapse = { expanded = false })
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 140.dp))
            RequestDialogs(requests)
        }
    }
}

private val PANE_GAP = 8.dp

@Composable
private fun SlideIn(visible: Boolean, fromStart: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally { if (fromStart) -it else it } + fadeIn(),
        exit = slideOutHorizontally { if (fromStart) -it else it } + fadeOut(),
    ) { content() }
}

@Composable
private fun PaneLayout(
    visible: List<Tab>,
    visited: List<Tab>,
    focused: Tab?,
    onFocus: (Tab) -> Unit,
    modifier: Modifier,
    content: @Composable (Tab) -> Unit,
) {
    val split = visible.size > 1
    Layout(
        modifier = modifier,
        content = {
            visited.forEach { tab ->
                key(tab) {
                    val shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)
                    Box(
                        Modifier
                            .layoutId(tab)
                            .then(
                                if (split) Modifier
                                    .clip(shape)
                                    .border(
                                        2.dp,
                                        if (tab == focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else Color.Transparent,
                                        shape,
                                    )
                                else Modifier
                            )
                            .pointerInput(tab) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    onFocus(tab)
                                }
                            },
                    ) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { content(tab) }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val gap = if (split) PANE_GAP.roundToPx() else 0
        val width = ((constraints.maxWidth - gap * (visible.size - 1)) / visible.size).coerceAtLeast(0)
        val placeables = visible.map { tab ->
            measurables.firstOrNull { it.layoutId == tab }?.measure(Constraints.fixed(width, constraints.maxHeight))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { index, placeable -> placeable?.place(index * (width + gap), 0) }
        }
    }
}

@Composable
private fun TabHost(tab: Tab, nav: NavHostController) {
    val lifecycle = LocalLifecycleOwner.current
    val owner = remember(lifecycle) {
        object : OnBackPressedDispatcherOwner {
            override val onBackPressedDispatcher = OnBackPressedDispatcher()
            override val lifecycle = lifecycle.lifecycle
        }
    }
    val padding = PaddingValues()
    CompositionLocalProvider(LocalNavController provides nav, LocalOnBackPressedDispatcherOwner provides owner) {
        NavHost(nav, startDestination = tab.route, modifier = Modifier.fillMaxSize()) {
            composable(Routes.HOME) { HomeScreen(padding) }
            composable(Routes.SEARCH) { SearchScreen(padding) }
            composable(Routes.LIBRARY) { LibraryScreen(padding) }
            composable(Routes.SETTINGS) { SettingsScreen(padding) }
            composable(Routes.SMART) { SmartDownloadsScreen(padding) }
            composable(Routes.STATS) { StatsScreen(padding) }
            composable(Routes.LOGIN) { LoginScreen() }
            composable(Routes.ALBUM) { CollectionScreen(it.decodedId(), padding) }
            composable(Routes.PLAYLIST) { CollectionScreen(it.decodedId(), padding) }
            composable(Routes.ARTIST) { ArtistScreen(it.decodedId(), padding) }
        }
    }
}

private fun NavBackStackEntry.decodedId(): String =
    URLDecoder.decode(arguments?.getString("id").orEmpty(), "UTF-8")
