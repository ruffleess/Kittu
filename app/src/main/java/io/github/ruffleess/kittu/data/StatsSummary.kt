package io.github.ruffleess.kittu.data

import io.github.ruffleess.kittu.innertube.ArtistRef
import io.github.ruffleess.kittu.innertube.Song
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

enum class StatsRange(val label: String, val days: Int?) {
    Week("Week", 7),
    Month("Month", 30),
    Year("Year", 365),
    All("All time", null),
}

data class SongStat(val song: Song, val time: SongTime)

data class ArtistStat(val artist: ArtistRef, val ms: Long, val plays: Int, val thumbnail: String?)

data class Bar(val label: String, val ms: Long)

data class StatsSummary(
    val totalMs: Long,
    val plays: Int,
    val songCount: Int,
    val artistCount: Int,
    val topSongs: List<SongStat>,
    val topArtists: List<ArtistStat>,
    val bars: List<Bar>,
    val hours: List<Long>,
    val activeDays: Int,
    val streak: Int,
    val longestStreak: Int,
    val bestDay: Pair<LocalDate, Long>?,
) {
    val isEmpty: Boolean get() = totalMs == 0L && plays == 0
}

object StatsCalculator {
    fun summarize(data: StatsData, range: StatsRange, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): StatsSummary {
        val todayDay = today.toEpochDay()
        val first = range.days?.let { todayDay - it + 1 } ?: (data.days.keys.minOrNull() ?: todayDay)
        val days = data.days.filterKeys { it in first..todayDay }

        val perSong = mutableMapOf<String, SongTime>()
        days.values.forEach { day -> day.songs.forEach { (id, time) -> perSong[id] = (perSong[id] ?: SongTime()) + time } }
        val songs = perSong.mapNotNull { (id, time) -> data.songs[id]?.let { SongStat(it, time) } }
            .filter { it.time.ms > 0 || it.time.plays > 0 }
            .sortedWith(compareByDescending<SongStat> { it.time.ms }.thenByDescending { it.time.plays })

        val artists = mutableMapOf<String, ArtistStat>()
        songs.forEach { stat ->
            stat.song.artists.forEach { artist ->
                val key = artist.id ?: artist.name.lowercase(locale)
                val current = artists[key]
                artists[key] = ArtistStat(
                    artist = current?.artist?.takeIf { it.id != null } ?: artist,
                    ms = (current?.ms ?: 0) + stat.time.ms,
                    plays = (current?.plays ?: 0) + stat.time.plays,
                    thumbnail = current?.thumbnail ?: stat.song.thumbnail,
                )
            }
        }

        val hours = List(24) { hour -> days.values.sumOf { it.hours.getOrNull(hour) ?: 0L } }
        val active = data.days.filterValues { it.totalMs > 0 }.keys.sorted()

        return StatsSummary(
            totalMs = perSong.values.sumOf { it.ms },
            plays = perSong.values.sumOf { it.plays },
            songCount = songs.size,
            artistCount = artists.size,
            topSongs = songs.take(TOP),
            topArtists = artists.values.sortedByDescending { it.ms }.take(TOP),
            bars = bars(days, range, first, today, locale),
            hours = hours,
            activeDays = days.count { it.value.totalMs > 0 },
            streak = currentStreak(active.toSet(), todayDay),
            longestStreak = longestStreak(active),
            bestDay = days.maxByOrNull { it.value.totalMs }?.takeIf { it.value.totalMs > 0 }?.let { LocalDate.ofEpochDay(it.key) to it.value.totalMs },
        )
    }

    private fun bars(days: Map<Long, DayStats>, range: StatsRange, first: Long, today: LocalDate, locale: Locale): List<Bar> {
        fun total(from: Long, to: Long) = days.filterKeys { it in from..to }.values.sumOf { it.totalMs }
        return when (range) {
            StatsRange.Week -> (0 until 7).map { offset ->
                val date = today.minusDays(6L - offset)
                Bar(date.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale), total(date.toEpochDay(), date.toEpochDay()))
            }
            StatsRange.Month -> (0 until 30).map { offset ->
                val date = today.minusDays(29L - offset)
                Bar(if (offset % 5 == 4) date.dayOfMonth.toString() else "", total(date.toEpochDay(), date.toEpochDay()))
            }
            StatsRange.Year -> (0 until 12).map { offset ->
                val month = today.withDayOfMonth(1).minusMonths(11L - offset)
                Bar(month.month.getDisplayName(TextStyle.NARROW_STANDALONE, locale), total(month.toEpochDay(), month.plusMonths(1).toEpochDay() - 1))
            }
            StatsRange.All -> {
                val start = LocalDate.ofEpochDay(first).withDayOfMonth(1)
                val months = ((today.year - start.year) * 12 + today.monthValue - start.monthValue + 1).coerceAtLeast(1)
                if (months <= 12) {
                    (0 until months).map { offset ->
                        val month = start.plusMonths(offset.toLong())
                        Bar(month.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale), total(month.toEpochDay(), month.plusMonths(1).toEpochDay() - 1))
                    }
                } else {
                    (start.year..today.year).map { year ->
                        Bar(year.toString(), total(LocalDate.of(year, 1, 1).toEpochDay(), LocalDate.of(year, 12, 31).toEpochDay()))
                    }
                }
            }
        }
    }

    private fun currentStreak(active: Set<Long>, today: Long): Int {
        var day = if (today in active) today else today - 1
        var count = 0
        while (day in active) {
            count++
            day--
        }
        return count
    }

    private fun longestStreak(sorted: List<Long>): Int {
        var best = 0
        var run = 0
        var previous: Long? = null
        for (day in sorted) {
            run = if (previous != null && day == previous + 1) run + 1 else 1
            best = maxOf(best, run)
            previous = day
        }
        return best
    }

    fun duration(ms: Long): String {
        val minutes = ms / 60_000
        val hours = minutes / 60
        return when {
            hours >= 24 -> "${hours / 24} d ${hours % 24} h"
            hours > 0 -> "$hours h ${minutes % 60} min"
            minutes > 0 -> "$minutes min"
            ms > 0 -> "< 1 min"
            else -> "0 min"
        }
    }

    private const val TOP = 10
}
