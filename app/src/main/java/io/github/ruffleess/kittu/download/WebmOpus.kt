package io.github.ruffleess.kittu.download

import java.io.IOException

class WebmOpus(val opusHead: ByteArray, val packets: List<ByteArray>, val endTrim: Long = 0) {

    companion object {
        private const val SEGMENT = 0x18538067L
        private const val TRACKS = 0x1654AE6BL
        private const val TRACK_ENTRY = 0xAEL
        private const val CODEC_ID = 0x86L
        private const val CODEC_PRIVATE = 0x63A2L
        private const val TRACK_NUMBER = 0xD7L
        private const val CLUSTER = 0x1F43B675L
        private const val BLOCK_GROUP = 0xA0L
        private const val BLOCK = 0xA1L
        private const val SIMPLE_BLOCK = 0xA3L
        private const val DISCARD_PADDING = 0x75A2L
        private val CONTAINERS = setOf(SEGMENT, TRACKS, TRACK_ENTRY, CLUSTER)

        fun parse(data: ByteArray): WebmOpus {
            val parser = Parser(data)
            parser.walk(0, data.size)
            val head = parser.codecPrivate ?: throw IOException("Missing OpusHead")
            if (parser.codecId != null && parser.codecId != "A_OPUS") throw IOException("Not an Opus track")
            return WebmOpus(head, parser.packets, (parser.discard * 48_000L + 500_000_000L) / 1_000_000_000L)
        }
    }

    private class Parser(val data: ByteArray) {
        var codecPrivate: ByteArray? = null
        var codecId: String? = null
        var trackNumber: Long? = null
        val packets = mutableListOf<ByteArray>()
        var discard = 0L
        private var groupDiscard = 0L

        private fun readId(pos: Int): Pair<Long, Int> {
            val first = data[pos].toInt() and 0xFF
            val length = Integer.numberOfLeadingZeros(first) - 23
            if (length !in 1..4) throw IOException("Bad element id at $pos")
            var value = 0L
            for (i in 0 until length) value = (value shl 8) or (data[pos + i].toLong() and 0xFF)
            return value to length
        }

        private fun readSize(pos: Int): Pair<Long, Int> {
            val first = data[pos].toInt() and 0xFF
            val length = Integer.numberOfLeadingZeros(first) - 23
            if (length !in 1..8) throw IOException("Bad element size at $pos")
            var value = (first and (0xFF shr length)).toLong()
            var unknown = value == (0xFF shr length).toLong()
            for (i in 1 until length) {
                val b = data[pos + i].toLong() and 0xFF
                if (b != 0xFFL) unknown = false
                value = (value shl 8) or b
            }
            return (if (unknown) -1L else value) to length
        }

        fun walk(start: Int, end: Int) {
            var pos = start
            while (pos < end) {
                val (id, idLength) = readId(pos)
                val (size, sizeLength) = readSize(pos + idLength)
                val body = pos + idLength + sizeLength
                val bodyEnd = if (size < 0) end else minOf(end.toLong(), body + size).toInt()
                when (id) {
                    in CONTAINERS -> walk(body, bodyEnd)
                    BLOCK_GROUP -> {
                        groupDiscard = 0
                        walk(body, bodyEnd)
                        discard = groupDiscard
                    }
                    CODEC_PRIVATE -> codecPrivate = data.copyOfRange(body, bodyEnd)
                    CODEC_ID -> codecId = String(data, body, bodyEnd - body, Charsets.US_ASCII).trimEnd('\u0000')
                    TRACK_NUMBER -> if (trackNumber == null) trackNumber = readUnsigned(body, bodyEnd)
                    SIMPLE_BLOCK -> {
                        discard = 0
                        block(body, bodyEnd)
                    }
                    BLOCK -> block(body, bodyEnd)
                    DISCARD_PADDING -> groupDiscard = readSigned(body, bodyEnd)
                }
                pos = bodyEnd
            }
        }

        private fun readUnsigned(start: Int, end: Int): Long {
            var value = 0L
            for (i in start until end) value = (value shl 8) or (data[i].toLong() and 0xFF)
            return value
        }

        private fun readSigned(start: Int, end: Int): Long {
            if (start >= end) return 0
            var value = data[start].toLong()
            for (i in start + 1 until end) value = (value shl 8) or (data[i].toLong() and 0xFF)
            return value
        }

        private fun block(start: Int, end: Int) {
            val (track, length) = readSize(start)
            if (trackNumber != null && track != trackNumber) return
            val flags = data[start + length + 2].toInt() and 0xFF
            val lacing = (flags shr 1) and 3
            val payload = start + length + 3
            if (lacing == 0) {
                packets.add(data.copyOfRange(payload, end))
                return
            }
            val count = (data[payload].toInt() and 0xFF) + 1
            var pos = payload + 1
            val sizes = IntArray(count)
            when (lacing) {
                1 -> for (i in 0 until count - 1) {
                    var size = 0
                    while (true) {
                        val b = data[pos++].toInt() and 0xFF
                        size += b
                        if (b != 255) break
                    }
                    sizes[i] = size
                }
                2 -> {
                    val each = (end - pos) / count
                    sizes.fill(each)
                }
                3 -> {
                    val (first, firstLength) = readSize(pos)
                    pos += firstLength
                    sizes[0] = first.toInt()
                    for (i in 1 until count - 1) {
                        val (raw, rawLength) = readSize(pos)
                        pos += rawLength
                        val bias = (1L shl (7 * rawLength - 1)) - 1
                        sizes[i] = sizes[i - 1] + (raw - bias).toInt()
                    }
                }
            }
            if (lacing != 2) sizes[count - 1] = end - pos - sizes.take(count - 1).sum()
            for (size in sizes) {
                packets.add(data.copyOfRange(pos, pos + size))
                pos += size
            }
        }
    }
}
