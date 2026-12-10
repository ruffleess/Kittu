package io.github.ruffleess.kittu.data

import io.github.ruffleess.kittu.innertube.ArtistRef
import io.github.ruffleess.kittu.innertube.Song
import io.github.ruffleess.kittu.playback.EdgeSilence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class StatsTest {
    private val today = LocalDate.of(2026, 12, 11)
    private val a = Song("a", "One", listOf(ArtistRef("Band", "UC1")))
    private val b = Song("b", "Two", listOf(ArtistRef("Band", "UC1"), ArtistRef("Guest")))

    private fun day(offset: Long) = today.minusDays(offset).toEpochDay()

    private val data = Stats.merge(
        StatsData(),
        mapOf(
            day(0) to mapOf("a" to SongTime(180_000, 1)),
            day(1) to mapOf("b" to SongTime(240_000, 1), "a" to SongTime(60_000, 1)),
            day(2) to mapOf("a" to SongTime(120_000, 1)),
            day(40) to mapOf("b" to SongTime(600_000, 3)),
        ),
        mapOf(day(0) to LongArray(24).also { it[21] = 180_000 }),
        mapOf("a" to a, "b" to b),
    )

    @Test
    fun weekCountsOnlyRecentDays() {
        val week = StatsCalculator.summarize(data, StatsRange.Week, today, Locale.US)
        assertEquals(600_000L, week.totalMs)
        assertEquals(4, week.plays)
        assertEquals(listOf("a", "b"), week.topSongs.map { it.song.id })
        assertEquals(7, week.bars.size)
        assertEquals(180_000L, week.bars.last().ms)
        assertEquals(21, week.hours.indices.maxBy { week.hours[it] })
        assertEquals(3, week.streak)
    }

    @Test
    fun allTimeCreditsEveryArtist() {
        val all = StatsCalculator.summarize(data, StatsRange.All, today, Locale.US)
        assertEquals(1_200_000L, all.totalMs)
        assertEquals("Band", all.topArtists.first().artist.name)
        assertEquals(1_200_000L, all.topArtists.first().ms)
        assertEquals(840_000L, all.topArtists.first { it.artist.name == "Guest" }.ms)
        assertEquals(3, all.longestStreak)
    }

    @Test
    fun mergeAddsToExistingDays() {
        val again = Stats.merge(data, mapOf(day(0) to mapOf("a" to SongTime(20_000, 0))), emptyMap(), emptyMap())
        assertEquals(SongTime(200_000, 1), again.days[day(0)]!!.songs["a"])
        assertEquals(180_000L, again.days[day(0)]!!.hours[21])
    }

    @Test
    fun trimsOnlyNearSongEdges() {
        assertTrue(EdgeSilence.shouldTrim(true, 1_000, 200_000))
        assertTrue(EdgeSilence.shouldTrim(true, 195_000, 200_000))
        assertFalse(EdgeSilence.shouldTrim(true, 100_000, 200_000))
        assertFalse(EdgeSilence.shouldTrim(false, 195_000, 200_000))
    }

    @Test
    fun formatsDurations() {
        assertEquals("3 h 25 min", StatsCalculator.duration(12_300_000))
        assertEquals("< 1 min", StatsCalculator.duration(5_000))
    }
}
