package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ruffleess.kittu.data.ArtistStat
import io.github.ruffleess.kittu.data.Bar
import io.github.ruffleess.kittu.data.SongStat
import io.github.ruffleess.kittu.data.Stats
import io.github.ruffleess.kittu.data.StatsCalculator
import io.github.ruffleess.kittu.data.StatsRange
import io.github.ruffleess.kittu.data.StatsSummary
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.components.Thumbnail
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(padding: PaddingValues) {
    val nav = LocalNavController.current
    val data by Stats.state.collectAsStateWithLifecycle()
    var range by rememberSaveable { mutableStateOf(StatsRange.Week) }
    var confirm by remember { mutableStateOf(false) }
    val summary = remember(data, range) { StatsCalculator.summarize(data, range) }
    LaunchedEffect(Unit) { Stats.flush() }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear statistics?") },
            text = { Text("All listening statistics on this device will be removed. Your history and liked songs are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    Stats.clear()
                    confirm = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Statistics") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                actions = {
                    if (data.days.isNotEmpty()) {
                        IconButton(onClick = { confirm = true }) { Icon(Icons.Rounded.DeleteSweep, "Clear statistics") }
                    }
                },
            )
        },
    ) { inner ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = inner.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    StatsRange.entries.forEachIndexed { index, entry ->
                        SegmentedButton(
                            selected = range == entry,
                            onClick = { range = entry },
                            shape = SegmentedButtonDefaults.itemShape(index, StatsRange.entries.size),
                        ) { Text(entry.label, maxLines = 1) }
                    }
                }
            }
            if (summary.isEmpty) {
                item { EmptyStats(range) }
            } else {
                item { Headline(summary) }
                item { Tiles(summary) }
                item {
                    ChartCard("Listening time", subtitle = summary.bestDay?.let { (date, ms) ->
                        "Best day: ${date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}, ${StatsCalculator.duration(ms)}"
                    }) { BarChart(summary.bars) }
                }
                item {
                    val peak = summary.hours.indices.maxByOrNull { summary.hours[it] }
                    ChartCard("When you listen", subtitle = peak?.let { "Mostly around ${hourLabel(it)}" }) {
                        BarChart(summary.hours.mapIndexed { hour, ms -> Bar(if (hour % 6 == 0) hourLabel(hour) else "", ms) }, highlight = peak)
                    }
                }
                if (summary.topSongs.isNotEmpty()) {
                    item { SectionTitle("Top songs") }
                    itemsIndexed(summary.topSongs, key = { _, stat -> "song" + stat.song.id }) { index, stat ->
                        TopSongRow(index, stat, summary.topSongs)
                    }
                }
                if (summary.topArtists.isNotEmpty()) {
                    item { SectionTitle("Top artists") }
                    itemsIndexed(summary.topArtists, key = { _, stat -> "artist" + (stat.artist.id ?: stat.artist.name) }) { index, stat ->
                        TopArtistRow(index, stat)
                    }
                }
            }
        }
    }
}

private fun hourLabel(hour: Int): String {
    val locale = Locale.getDefault()
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "j")
    return LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
private fun EmptyStats(range: StatsRange) {
    Column(
        Modifier.fillMaxWidth().padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.Insights, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(
            if (range == StatsRange.All) "Play some music and your statistics will show up here" else "Nothing played in this period yet",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Headline(summary: StatsSummary) {
    Column {
        Text("You listened for", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            StatsCalculator.duration(summary.totalMs),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun Tiles(summary: StatsSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Plays", summary.plays.toString(), Modifier.weight(1f))
            Tile("Songs", summary.songCount.toString(), Modifier.weight(1f))
            Tile("Artists", summary.artistCount.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Days listened", summary.activeDays.toString(), Modifier.weight(1f))
            Tile("Day streak", summary.streak.toString(), Modifier.weight(1f))
            Tile("Best streak", summary.longestStreak.toString(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String?, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun BarChart(bars: List<Bar>, highlight: Int? = null) {
    val max = bars.maxOfOrNull { it.ms }?.coerceAtLeast(1) ?: 1
    val strong = MaterialTheme.colorScheme.primary
    val soft = MaterialTheme.colorScheme.primary.copy(alpha = if (highlight == null) 1f else 0.45f)
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    Column {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val slot = size.width / bars.size
            val gap = (slot * 0.25f).coerceAtMost(8.dp.toPx())
            val width = slot - gap
            val radius = CornerRadius((width / 2).coerceAtMost(6.dp.toPx()))
            bars.forEachIndexed { index, bar ->
                val x = index * slot + gap / 2
                drawRoundRect(empty, Offset(x, 0f), Size(width, size.height), radius)
                if (bar.ms > 0) {
                    val height = (size.height * bar.ms / max).coerceAtLeast(width.coerceAtMost(4.dp.toPx()))
                    val color: Color = if (highlight == null || index == highlight) strong else soft
                    drawRoundRect(color, Offset(x, size.height - height), Size(width, height), radius)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            bars.forEach { bar ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                    Text(
                        bar.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.wrapContentWidth(unbounded = true),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Rank(index: Int) {
    Text(
        "${index + 1}",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = if (index < 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(28.dp),
    )
}

@Composable
private fun TopSongRow(index: Int, stat: SongStat, all: List<SongStat>) {
    val player = LocalPlayer.current
    Row(
        Modifier.fillMaxWidth().clickable { player.playSongs(all.map { it.song }, index) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Rank(index)
        Spacer(Modifier.width(8.dp))
        Thumbnail(stat.song.thumbnail, Modifier.size(52.dp), RoundedCornerShape(8.dp), 120)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stat.song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stat.song.artistsText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(StatsCalculator.duration(stat.time.ms), style = MaterialTheme.typography.labelLarge)
            Text(
                "${stat.time.plays} ${if (stat.time.plays == 1) "play" else "plays"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TopArtistRow(index: Int, stat: ArtistStat) {
    val nav = LocalNavController.current
    val id = stat.artist.id
    Row(
        Modifier.fillMaxWidth().clickable(enabled = id != null) { id?.let { nav.navigate(Routes.artist(it)) } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Rank(index)
        Spacer(Modifier.width(8.dp))
        Thumbnail(stat.thumbnail, Modifier.size(52.dp), CircleShape, 120)
        Spacer(Modifier.width(12.dp))
        Text(
            stat.artist.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(StatsCalculator.duration(stat.ms), style = MaterialTheme.typography.labelLarge)
            Text(
                "${stat.plays} ${if (stat.plays == 1) "play" else "plays"}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
