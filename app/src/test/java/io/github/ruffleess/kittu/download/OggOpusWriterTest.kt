package io.github.ruffleess.kittu.download

import org.junit.Assert.assertEquals
import org.junit.Test

class OggOpusWriterTest {

    @Test
    fun crcMatchesOggReference() {
        assertEquals(0x89A1897F.toInt(), OggOpusWriter.crc("123456789".toByteArray()))
    }

    @Test
    fun countsOpusSamples() {
        assertEquals(960, OggOpusWriter.samples(byteArrayOf(0xF8.toByte())))
        assertEquals(1920, OggOpusWriter.samples(byteArrayOf(0xF9.toByte())))
        assertEquals(2880, OggOpusWriter.samples(byteArrayOf(0x18.toByte())))
    }

    @Test
    fun buildsOpusTags() {
        val tags = OggOpusWriter.tags(listOf("TITLE" to "Song", "ARTIST" to ""), null)
        assertEquals("OpusTags", String(tags, 0, 8))
        assertEquals(1, tags[8 + 4 + 5].toInt())
    }
}
