package io.github.ruffleess.kittu.innertube

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTest {
    @Test
    fun parsesTimestamps() {
        val lines = Lyrics.parse("[ar:Daft Punk]\n[00:12.34] Like the legend\n[01:02.5]Of the phoenix\n[00:05.123][00:30.00] Again\n[02:00]\n")
        assertEquals(listOf(5123L, 12340L, 30000L, 62500L, 120000L), lines.map { it.time })
        assertEquals(listOf("Again", "Like the legend", "Again", "Of the phoenix", ""), lines.map { it.text })
    }
}
