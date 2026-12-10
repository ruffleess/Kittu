package io.github.ruffleess.kittu.ui.player

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.outlined.HeartBroken
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.data.Library
import io.github.ruffleess.kittu.data.Prefs
import io.github.ruffleess.kittu.data.Share
import io.github.ruffleess.kittu.playback.PlayerState
import io.github.ruffleess.kittu.playback.artwork
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.components.SongMenu
import io.github.ruffleess.kittu.ui.components.Thumbnail
import io.github.ruffleess.kittu.ui.components.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val FORMAT_VISIBLE_MS = 40_000L

@Composable
fun PlayerTheme(colors: ArtColors, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.forArt(colors)) {
        CompositionLocalProvider(LocalContentColor provides colors.content, content = content)
    }
}

@Composable
fun PlayerBackground(colors: ArtColors, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.background(Brush.verticalGradient(listOf(colors.top, colors.bottom)))) { content() }
}

@Composable
fun PlayerScreen(
    colors: ArtColors,
    split: Boolean,
    panel: PlayerPanel?,
    onPanel: (PlayerPanel?) -> Unit,
    onCollapse: () -> Unit,
) {
    val player = LocalPlayer.current
    val state by player.state.collectAsStateWithLifecycle()
    val settings by Prefs.state.collectAsStateWithLifecycle()
    val song = state.current

    LaunchedEffect(song == null) { if (song == null) onCollapse() }
    if (song == null) return

    val backdrop = settings.artBackground
    PlayerTheme(colors) {
        PlayerBackground(colors, Modifier.fillMaxSize()) {
            if (backdrop && (split || panel == null)) ArtBackdrop(song.thumbnail, colors)
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TopBar(state, onCollapse, backdrop && (split || panel == null))
                if (!split && panel != null) {
                    PanelHeader(panel, onPanel)
                    PanelContent(panel, song, state, Modifier.weight(1f).fillMaxWidth())
                    CompactControls(state)
                } else {
                    Artwork(state, backdrop, Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp))
                    SongInfo(state, onPanel, onCollapse, panel)
                    Spacer(Modifier.height(12.dp))
                    Progress(state)
                    Spacer(Modifier.height(8.dp))
                    Controls(state)
                    Spacer(Modifier.height(12.dp))
                    Actions(state, panel, onPanel)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun TopBar(state: PlayerState, onCollapse: () -> Unit, overArt: Boolean) {
    val song = state.current ?: return
    var menu by remember { mutableStateOf(false) }
    var showFormat by remember { mutableStateOf(false) }
    LaunchedEffect(song.id, state.startedAt, state.audio != null) {
        val left = FORMAT_VISIBLE_MS - (System.currentTimeMillis() - state.startedAt)
        showFormat = state.audio != null && left > 0
        if (showFormat) {
            delay(left)
            showFormat = false
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onCollapse) { Icon(Icons.Rounded.KeyboardArrowDown, "Collapse") }
        AnimatedContent(
            targetState = if (showFormat) state.audio?.label ?: "Now playing" else "Now playing",
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f),
            label = "format",
        ) { text ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (text == "Now playing") FontWeight.Normal else FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .then(
                            if (overArt) Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f), RoundedCornerShape(50))
                            else Modifier
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
            SongMenu(song, menu, onDismiss = { menu = false }, onNavigate = onCollapse)
        }
    }
}

@Composable
private fun Artwork(state: PlayerState, backdrop: Boolean, modifier: Modifier) {
    val player = LocalPlayer.current
    val song = state.current ?: return
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val playing by rememberUpdatedState(state.isPlaying)
    val artScale by animateFloatAsState(if (state.isPlaying || backdrop) 1f else 0.9f, label = "art")
    BoxWithConstraints(
        modifier
            .pointerGestures(
                onTap = { player.toggle() },
                onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    Prefs.update { it.copy(artBackground = !it.artBackground) }
                },
                onDrag = { amount -> scope.launch { offset.snapTo(offset.value + amount) } },
                onDragEnd = { width ->
                    val value = offset.value
                    scope.launch {
                        when {
                            value > width * 0.22f -> {
                                offset.animateTo(width.toFloat())
                                player.previousTrack()
                                offset.snapTo(-width * 0.4f)
                            }
                            value < -width * 0.22f -> {
                                offset.animateTo(-width.toFloat())
                                player.nextTrack()
                                offset.snapTo(width * 0.4f)
                            }
                        }
                        offset.animateTo(0f)
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        if (!backdrop) {
            Thumbnail(
                song.thumbnail,
                Modifier
                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                    .graphicsLayer {
                        translationX = offset.value
                        alpha = 1f - (abs(offset.value) / width).coerceIn(0f, 0.6f)
                        rotationZ = offset.value / width * 6f
                    }
                    .scale(artScale),
                RoundedCornerShape(28.dp),
                1080,
            )
        } else if (!playing) {
            Icon(
                Icons.Rounded.Pause,
                null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.size(64.dp).graphicsLayer { translationX = offset.value },
            )
        }
    }
}

@Composable
private fun Modifier.pointerGestures(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Int) -> Unit,
): Modifier {
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)
    return this
        .pointerInput(Unit) {
            detectTapGestures(onTap = { tap() }, onLongPress = { longPress() })
        }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = { dragEnd(size.width) },
                onDragCancel = { dragEnd(size.width) },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    drag(amount)
                },
            )
        }
}

@Composable
private fun ArtBackdrop(url: String?, colors: ArtColors) {
    val model = artwork(url, 1200)
    Box(Modifier.fillMaxSize().clipToBounds()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BottomSquare(Modifier.blur(40.dp)) { AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.12f to Color.Black,
                            0.88f to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            BottomSquare(Modifier) { AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to colors.bottom.copy(alpha = 0.95f),
                        0.1f to colors.bottom.copy(alpha = 0.85f),
                        0.18f to colors.bottom.copy(alpha = 0.4f),
                        0.28f to Color.Transparent,
                        0.45f to Color.Transparent,
                        0.75f to colors.bottom.copy(alpha = 0.85f),
                        1f to colors.bottom.copy(alpha = 0.95f),
                    )
                ),
        )
    }
}

@Composable
private fun BottomSquare(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = { Box(modifier) { content() } }, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val side = maxOf(constraints.maxWidth, constraints.maxHeight)
        val placeable = measurables.first().measure(Constraints.fixed(side, side))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((constraints.maxWidth - side) / 2, constraints.maxHeight - side)
        }
    }
}

@Composable
private fun SongInfo(state: PlayerState, onPanel: (PlayerPanel?) -> Unit, onCollapse: () -> Unit, panel: PlayerPanel?) {
    val player = LocalPlayer.current
    val nav = LocalNavController.current
    val song = state.current ?: return
    val library by Library.state.collectAsStateWithLifecycle()
    val liked = library.liked.any { it.id == song.id }
    val disliked = song.id in library.disliked
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.basicMarquee(),
            )
            Text(
                song.artistsText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.then(
                    song.artists.firstOrNull { it.id != null }?.let { artist ->
                        Modifier.clickable {
                            onCollapse()
                            nav.navigate(Routes.artist(artist.id!!))
                        }
                    } ?: Modifier
                ),
            )
        }
        IconToggleButton(
            checked = disliked,
            onCheckedChange = {
                if (Actions.toggleDislike(song)) player.dislikeCurrent()
            },
        ) {
            Icon(if (disliked) Icons.Rounded.HeartBroken else Icons.Outlined.HeartBroken, "Dislike")
        }
        IconToggleButton(checked = liked, onCheckedChange = { Actions.toggle(song) }) {
            Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like")
        }
        IconToggleButton(
            checked = panel == PlayerPanel.Comments,
            onCheckedChange = { onPanel(if (panel == PlayerPanel.Comments) null else PlayerPanel.Comments) },
        ) {
            Icon(Icons.Rounded.ChatBubbleOutline, "Comments")
        }
    }
}

@Composable
private fun Progress(state: PlayerState) {
    val player = LocalPlayer.current
    val position by rememberPosition(player, state)
    var seeking by remember { mutableStateOf<Float?>(null) }
    val duration = state.duration.coerceAtLeast(1)
    Slider(
        value = seeking ?: (position.toFloat() / duration).coerceIn(0f, 1f),
        onValueChange = { seeking = it },
        onValueChangeFinished = {
            seeking?.let { player.seekTo((it * duration).toLong()) }
            seeking = null
        },
    )
    Row(Modifier.fillMaxWidth()) {
        Text(
            formatDuration(seeking?.let { (it * duration).toLong() } ?: position),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            if (state.duration > 0) formatDuration(state.duration) else "--:--",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Controls(state: PlayerState) {
    val player = LocalPlayer.current
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconToggleButton(checked = state.shuffle, onCheckedChange = { player.toggleShuffle() }) {
            Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = player::previous, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(36.dp))
        }
        PlayButton(state, Modifier.size(width = 96.dp, height = 72.dp), 40)
        IconButton(onClick = player::next, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(36.dp))
        }
        IconButton(onClick = player::cycleRepeat) {
            Icon(
                if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                "Repeat",
                tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlayButton(state: PlayerState, modifier: Modifier, icon: Int) {
    val player = LocalPlayer.current
    Surface(
        onClick = player::toggle,
        modifier = modifier,
        shape = RoundedCornerShape(if (state.isPlaying) 24.dp else 36.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.isBuffering && !state.isPlaying) {
                CircularProgressIndicator(Modifier.size((icon * 0.8f).dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
            } else {
                Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", Modifier.size(icon.dp))
            }
        }
    }
}

@Composable
private fun CompactControls(state: PlayerState) {
    val player = LocalPlayer.current
    val song = state.current ?: return
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Progress(state)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(song.thumbnail, Modifier.size(48.dp), RoundedCornerShape(10.dp), 226)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artistsText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = player::previous) { Icon(Icons.Rounded.SkipPrevious, "Previous") }
            PlayButton(state, Modifier.size(56.dp), 28)
            IconButton(onClick = player::next) { Icon(Icons.Rounded.SkipNext, "Next") }
        }
    }
}

@Composable
private fun Actions(state: PlayerState, panel: PlayerPanel?, onPanel: (PlayerPanel?) -> Unit) {
    val song = state.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        IconToggleButton(checked = panel == PlayerPanel.Lyrics, onCheckedChange = { onPanel(if (panel == PlayerPanel.Lyrics) null else PlayerPanel.Lyrics) }) {
            Icon(Icons.Rounded.Lyrics, "Lyrics")
        }
        IconToggleButton(checked = panel == PlayerPanel.Queue, onCheckedChange = { onPanel(if (panel == PlayerPanel.Queue) null else PlayerPanel.Queue) }) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Queue")
        }
        IconButton(onClick = { scope.launch { Share.send(context, song) } }) { Icon(Icons.Rounded.Share, "Share") }
    }
}

@Composable
fun PanelPane(colors: ArtColors, panel: PlayerPanel, onPanel: (PlayerPanel?) -> Unit, modifier: Modifier = Modifier) {
    val player = LocalPlayer.current
    val state by player.state.collectAsStateWithLifecycle()
    val song = state.current ?: return
    PlayerTheme(colors) {
        PlayerBackground(colors, modifier) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                PanelHeader(panel, onPanel)
                Spacer(Modifier.height(8.dp))
                PanelContent(panel, song, state, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}
