package io.github.ruffleess.kittu.ui.player

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.data.Actions
import io.github.ruffleess.kittu.innertube.Comment
import io.github.ruffleess.kittu.innertube.Continuation
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Lyrics
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.innertube.SongLyrics
import io.github.ruffleess.kittu.playback.PlayerState
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.components.SongRow
import io.github.ruffleess.kittu.ui.components.Thumbnail
import kotlinx.coroutines.launch

enum class PlayerPanel(val label: String) { Lyrics("Lyrics"), Queue("Up next"), Comments("Comments") }

@Composable
fun PanelHeader(panel: PlayerPanel, onPanel: (PlayerPanel?) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            PlayerPanel.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = entry == panel,
                    onClick = { onPanel(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index, PlayerPanel.entries.size),
                    icon = {},
                    label = { Text(entry.label, maxLines = 1) },
                )
            }
        }
        IconButton(onClick = { onPanel(null) }) { Icon(Icons.Rounded.Close, "Close") }
    }
}

@Composable
fun PanelContent(panel: PlayerPanel, song: Song, state: PlayerState, modifier: Modifier = Modifier) {
    when (panel) {
        PlayerPanel.Lyrics -> LyricsPanel(song, state, modifier)
        PlayerPanel.Queue -> QueuePanel(state, modifier)
        PlayerPanel.Comments -> CommentsPanel(song, modifier)
    }
}

@Composable
private fun Message(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

private data class QueueEntry(val key: String, val song: Song, val auto: Boolean)

@Composable
private fun QueuePanel(state: PlayerState, modifier: Modifier) {
    val player = LocalPlayer.current
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (state.index - 1).coerceAtLeast(0))
    val entries = remember { mutableStateListOf<QueueEntry>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    var playingKey by remember { mutableStateOf<String?>(null) }
    val latest by rememberUpdatedState(state)

    LaunchedEffect(state.queue, state.auto) {
        if (dragging != null) return@LaunchedEffect
        val seen = mutableMapOf<String, Int>()
        val fresh = state.queue.mapIndexed { index, song ->
            val count = seen.merge(song.id, 1, Int::plus) ?: 1
            QueueEntry("${song.id}#$count", song, state.auto.getOrNull(index) == true)
        }
        entries.clear()
        entries.addAll(fresh)
    }

    fun drop() {
        val key = dragging ?: return
        val to = entries.indexOfFirst { it.key == key }
        val current = entries.indexOfFirst { it.key == playingKey }
        val auto = key != playingKey && to > current && to > 0 && entries[to - 1].auto
        if (to >= 0 && dragFrom >= 0) {
            entries[to] = entries[to].copy(auto = auto)
            player.move(dragFrom, to, auto)
        }
        dragging = null
        dragFrom = -1
        offset = 0f
    }

    LazyColumn(state = list, modifier = modifier.fillMaxSize()) {
        itemsIndexed(entries, key = { _, entry -> entry.key }) { index, entry ->
            val isDragged = entry.key == dragging
            val separator = entry.auto && index > state.index && (index == 0 || !entries[index - 1].auto)
            Column(
                Modifier
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragged) offset else 0f
                        shadowElevation = if (isDragged) 12f else 0f
                    }
                    .then(if (isDragged) Modifier else Modifier.animateItem()),
            ) {
                if (separator) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f))
                        Text(
                            "  Autoplay  ",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(Modifier.weight(1f))
                    }
                }
                SongRow(
                    song = entry.song,
                    onClick = { player.skipTo(index) },
                    active = index == state.index,
                    modifier = Modifier.background(if (isDragged) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent),
                    trailing = {
                        if (index != state.index) {
                            IconButton(onClick = { player.remove(index) }) { Icon(Icons.Rounded.Close, "Remove") }
                        }
                        Icon(
                            Icons.Rounded.DragHandle,
                            "Reorder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(40.dp)
                                .padding(8.dp)
                                .pointerInput(entry.key) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragging = entry.key
                                            dragFrom = entries.indexOfFirst { it.key == entry.key }
                                            playingKey = entries.getOrNull(latest.index)?.key
                                            offset = 0f
                                        },
                                        onDragEnd = { drop() },
                                        onDragCancel = { drop() },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            offset += amount.y
                                            val items = list.layoutInfo.visibleItemsInfo
                                            val self = items.firstOrNull { it.key == entry.key } ?: return@detectDragGestures
                                            val center = self.offset + offset + self.size / 2f
                                            val target = items.firstOrNull { it.key != entry.key && center > it.offset && center < it.offset + it.size }
                                            if (target != null) {
                                                val from = entries.indexOfFirst { it.key == entry.key }
                                                val to = target.index
                                                if (from >= 0 && to in entries.indices && from != to) {
                                                    entries.add(to, entries.removeAt(from))
                                                    offset -= (target.offset - self.offset)
                                                }
                                            }
                                        },
                                    )
                                },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun LyricsPanel(song: Song, state: PlayerState, modifier: Modifier) {
    val lyrics by produceState<Result<SongLyrics?>?>(null, song.id) {
        value = runCatching { Lyrics.get(song, state.duration) }
    }
    val result = lyrics
    when {
        result == null -> Loading(modifier)
        result.isFailure -> Message("Couldn't load lyrics", modifier)
        result.getOrNull() == null -> Message("No lyrics for this song", modifier)
        else -> {
            val found = result.getOrThrow()!!
            Column(modifier.fillMaxSize()) {
                if (found.synced) SyncedLyrics(found, state, Modifier.weight(1f))
                else Text(
                    found.plain.orEmpty(),
                    style = MaterialTheme.typography.titleLarge.copy(lineHeight = MaterialTheme.typography.titleLarge.lineHeight * 1.25f),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                )
                Text(
                    "Lyrics from ${found.source}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SyncedLyrics(lyrics: SongLyrics, state: PlayerState, modifier: Modifier) {
    val player = LocalPlayer.current
    val lines = lyrics.lines.orEmpty()
    val position by rememberPosition(player, state, 100)
    val current by remember(lines) { derivedStateOf { lines.indexOfLast { it.time <= position + 200 } } }
    val list = rememberLazyListState()
    var touched by remember { mutableLongStateOf(0L) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) touched = System.currentTimeMillis()
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(current) {
        if (System.currentTimeMillis() - touched > 3000) list.animateScrollToItem(current.coerceAtLeast(0))
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val lead = maxHeight * 0.3f
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = lead, bottom = maxHeight * 0.6f),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().nestedScroll(connection),
        ) {
            itemsIndexed(lines) { index, line ->
                val active = index == current
                Text(
                    line.text.ifEmpty { "♪" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(
                        alpha = when {
                            active -> 1f
                            index < current -> 0.35f
                            else -> 0.5f
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            touched = 0
                            player.seekTo(line.time)
                        }
                        .padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun CommentsPanel(song: Song, modifier: Modifier) {
    val account by AccountStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val comments = remember(song.id) { mutableStateListOf<Comment>() }
    var next by remember(song.id) { mutableStateOf<Continuation?>(null) }
    var count by remember(song.id) { mutableStateOf<String?>(null) }
    var create by remember(song.id) { mutableStateOf<String?>(null) }
    var loading by remember(song.id) { mutableStateOf(true) }
    var failed by remember(song.id) { mutableStateOf(false) }
    var draft by remember(song.id) { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    suspend fun load(continuation: Continuation?) {
        loading = true
        runCatching { if (continuation == null) InnerTube.comments(song.id) else InnerTube.comments(continuation) }
            .onSuccess { page ->
                if (continuation == null) {
                    comments.clear()
                    count = page.count
                    create = page.createParams
                }
                comments.addAll(page.comments.filter { new -> comments.none { it.id == new.id } })
                next = page.continuation
                failed = false
            }
            .onFailure { failed = comments.isEmpty() }
        loading = false
    }

    LaunchedEffect(song.id) { load(null) }
    LaunchedEffect(list, song.id) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index to list.layoutInfo.totalItemsCount }
            .collect { (last, total) ->
                if (last != null && last >= total - 4 && !loading && next != null) load(next)
            }
    }

    when {
        loading && comments.isEmpty() -> Loading(modifier)
        failed -> Message("Couldn't load comments", modifier)
        comments.isEmpty() && create == null -> Message("No comments on this song", modifier)
        else -> LazyColumn(state = list, modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item {
                Column {
                    count?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    val params = create
                    if (account.account != null && params != null) {
                        Spacer(Modifier.height(8.dp))
                        fun send() {
                            val text = draft.trim()
                            if (text.isEmpty() || posting) return
                            posting = true
                            scope.launch {
                                runCatching { InnerTube.postComment(params, text) }
                                    .onSuccess {
                                        draft = ""
                                        Actions.message("Comment posted")
                                        load(null)
                                    }
                                    .onFailure { Actions.message("Couldn't post your comment") }
                                posting = false
                            }
                        }
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("Add a comment") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !posting,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send() }),
                            trailingIcon = {
                                IconButton(onClick = { send() }, enabled = draft.isNotBlank() && !posting) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, "Post")
                                }
                            },
                        )
                    }
                }
            }
            items(comments, key = { it.id }) { comment -> CommentRow(comment) }
            if (next != null) item { Loading(Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun CommentRow(comment: Comment) {
    var expanded by remember { mutableStateOf(false) }
    Row {
        Thumbnail(comment.avatar, Modifier.size(36.dp), CircleShape, 88)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    comment.author,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (comment.isCreator) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    "  ${comment.published}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                comment.text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { expanded = !expanded },
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                comment.likes?.takeIf { it != "0" }?.let {
                    Icon(Icons.Rounded.ThumbUp, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(" $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                }
                comment.replies?.takeIf { it != "0" }?.let {
                    Icon(Icons.Rounded.ChatBubbleOutline, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(" $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

fun PlayerPanel.icon() = when (this) {
    PlayerPanel.Lyrics -> Icons.Rounded.Lyrics
    PlayerPanel.Queue -> Icons.AutoMirrored.Rounded.QueueMusic
    PlayerPanel.Comments -> Icons.Rounded.ChatBubbleOutline
}
