package io.github.ruffleess.kittu.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

class ChunkedDataSource(private val upstream: DataSource, private val chunk: Long) : DataSource {

    class Factory(private val upstream: DataSource.Factory, private val chunk: Long = 2L * 1024 * 1024) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedDataSource(upstream.createDataSource(), chunk)
    }

    private var spec: DataSpec? = null
    private var position = 0L
    private var end = C.LENGTH_UNSET.toLong()
    private var chunkEnd = 0L
    private var opened = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.uri.scheme?.startsWith("http") != true) {
            spec = null
            opened = true
            return upstream.open(dataSpec)
        }
        spec = dataSpec
        position = dataSpec.position
        end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.position + dataSpec.length else C.LENGTH_UNSET.toLong()
        openChunk()
        val total = total()
        if (end == C.LENGTH_UNSET.toLong() && total != null) end = total
        return if (end == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else end - dataSpec.position
    }

    private fun openChunk() {
        val base = spec ?: return
        var length = chunk
        if (end != C.LENGTH_UNSET.toLong()) length = minOf(length, end - position)
        val opened = upstream.open(base.buildUpon().setPosition(position).setLength(length).build())
        chunkEnd = position + if (opened == C.LENGTH_UNSET.toLong()) length else opened
        this.opened = true
    }

    private fun total(): Long? = upstream.responseHeaders.entries
        .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
        ?.value?.firstOrNull()?.substringAfterLast('/')?.toLongOrNull()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (spec == null) return upstream.read(buffer, offset, length)
        while (true) {
            if (end != C.LENGTH_UNSET.toLong() && position >= end) return C.RESULT_END_OF_INPUT
            val read = upstream.read(buffer, offset, length)
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                return read
            }
            if (position < chunkEnd || (end != C.LENGTH_UNSET.toLong() && position >= end)) return C.RESULT_END_OF_INPUT
            upstream.close()
            opened = false
            openChunk()
        }
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (opened) upstream.close()
        opened = false
        spec = null
    }
}
