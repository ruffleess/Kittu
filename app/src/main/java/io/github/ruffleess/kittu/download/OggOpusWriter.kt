package io.github.ruffleess.kittu.download

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.random.Random

data class Picture(val mime: String, val width: Int, val height: Int, val data: ByteArray)

class OggOpusWriter(private val out: OutputStream) {
    private val serial = Random.nextInt()
    private var sequence = 0

    companion object {
        private const val CONTINUED = 0x01
        private const val FIRST = 0x02
        private const val LAST = 0x04
        private const val MAX_PAGE_BYTES = 4096

        private val crcTable = IntArray(256) { index ->
            var r = index shl 24
            repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
            r
        }

        fun crc(data: ByteArray): Int {
            var crc = 0
            for (b in data) crc = (crc shl 8) xor crcTable[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
            return crc
        }

        fun samples(packet: ByteArray): Int {
            if (packet.isEmpty()) return 0
            val toc = packet[0].toInt() and 0xFF
            val config = toc shr 3
            val frameSize = when {
                config < 12 -> intArrayOf(480, 960, 1920, 2880)[config and 3]
                config < 16 -> intArrayOf(480, 960)[config and 1]
                else -> intArrayOf(120, 240, 480, 960)[config and 3]
            }
            val frames = when (toc and 3) {
                0 -> 1
                1, 2 -> 2
                else -> if (packet.size > 1) packet[1].toInt() and 0x3F else 0
            }
            return frames * frameSize
        }

        fun tags(comments: List<Pair<String, String>>, picture: Picture?): ByteArray {
            val vendor = "Kittu".toByteArray()
            val entries = comments.filter { it.second.isNotBlank() }.map { "${it.first}=${it.second}".toByteArray() }.toMutableList()
            if (picture != null) entries.add("METADATA_BLOCK_PICTURE=${Base64.getEncoder().encodeToString(pictureBlock(picture))}".toByteArray())
            val buffer = ByteArrayOutputStream()
            buffer.write("OpusTags".toByteArray())
            buffer.write(le32(vendor.size))
            buffer.write(vendor)
            buffer.write(le32(entries.size))
            for (entry in entries) {
                buffer.write(le32(entry.size))
                buffer.write(entry)
            }
            return buffer.toByteArray()
        }

        private fun pictureBlock(picture: Picture): ByteArray {
            val mime = picture.mime.toByteArray()
            val buffer = ByteBuffer.allocate(32 + mime.size + picture.data.size).order(ByteOrder.BIG_ENDIAN)
            buffer.putInt(3)
            buffer.putInt(mime.size)
            buffer.put(mime)
            buffer.putInt(0)
            buffer.putInt(picture.width)
            buffer.putInt(picture.height)
            buffer.putInt(24)
            buffer.putInt(0)
            buffer.putInt(picture.data.size)
            buffer.put(picture.data)
            return buffer.array()
        }

        private fun le32(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
    }

    fun write(source: WebmOpus, comments: List<Pair<String, String>>, picture: Picture?) {
        writePacketPages(source.opusHead, FIRST)
        writePacketPages(tags(comments, picture), 0)
        var granule = 0L
        val segments = mutableListOf<Int>()
        val body = ByteArrayOutputStream()
        val packets = source.packets
        for ((index, packet) in packets.withIndex()) {
            val lacing = lacing(packet.size)
            if (segments.isNotEmpty() && (segments.size + lacing.size > 255 || body.size() + packet.size > MAX_PAGE_BYTES)) {
                page(0, granule, segments, body.toByteArray())
                segments.clear()
                body.reset()
            }
            segments.addAll(lacing)
            body.write(packet)
            granule += samples(packet)
            if (index == packets.lastIndex) page(LAST, (granule - source.endTrim).coerceAtLeast(0), segments, body.toByteArray())
        }
        if (packets.isEmpty()) page(LAST, 0, emptyList(), ByteArray(0))
        out.flush()
    }

    private fun lacing(size: Int): List<Int> = List(size / 255) { 255 } + (size % 255)

    private fun writePacketPages(packet: ByteArray, flags: Int) {
        val lacing = lacing(packet.size)
        var offset = 0
        var segmentIndex = 0
        var continued = false
        while (segmentIndex < lacing.size) {
            val chunk = lacing.subList(segmentIndex, minOf(segmentIndex + 255, lacing.size))
            val bytes = chunk.sum()
            val finished = segmentIndex + chunk.size == lacing.size
            val pageFlags = (if (continued) CONTINUED else 0) or (if (segmentIndex == 0) flags else 0)
            page(pageFlags, if (finished) 0 else -1, chunk, packet.copyOfRange(offset, offset + bytes))
            offset += bytes
            segmentIndex += chunk.size
            continued = true
        }
    }

    private fun page(flags: Int, granule: Long, segments: List<Int>, body: ByteArray) {
        val header = ByteBuffer.allocate(27 + segments.size).order(ByteOrder.LITTLE_ENDIAN)
        header.put("OggS".toByteArray())
        header.put(0)
        header.put(flags.toByte())
        header.putLong(granule)
        header.putInt(serial)
        header.putInt(sequence++)
        header.putInt(0)
        header.put(segments.size.toByte())
        for (segment in segments) header.put(segment.toByte())
        val page = header.array() + body
        val checksum = crc(page)
        ByteBuffer.wrap(page, 22, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(checksum)
        out.write(page)
    }
}
