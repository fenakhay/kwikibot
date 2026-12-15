@file:OptIn(ExperimentalForeignApi::class)

package com.fenakhay.kwikibot.client.model.dump

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.free
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.pin
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.io.Buffer
import kotlinx.io.RawSource
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.inflateReset
import platform.zlib.z_stream

/** How many compressed bytes are handed to zlib at a time. */
private const val INPUT = 1 shl 16

/** zlib's window bits for a 32 KiB window, plus 16 for a gzip wrapper and no other. */
private const val GZIP_WINDOW_BITS = 15 + 16

/** gzip through the system's zlib, which inflates several times as fast as [GzipSource] does here. */
internal actual fun gunzipping(source: RawSource): RawSource = ZlibGunzip(SourceBytes(source))

internal actual fun gunzippedBytes(source: RawSource): ByteInput = ZlibGunzip(SourceBytes(source))

/**
 * gzip inflated by zlib, every member of it in turn, failing as [GzipSource] does: [DumpFormatException] with
 * [DumpFormatException.Code.UNEXPECTED_EOF] where the data ends early,
 * [DumpFormatException.Code.BAD_CHECKSUM] where a member's checksum or length is wrong, and
 * [DumpFormatException.Code.BAD_DATA] for anything else zlib refuses, such as data that is not gzip.
 *
 * A failure part way through a read waits for the next one, so that what came before it is still handed on.
 */
private class ZlibGunzip(private val compressed: ByteInput) : RawSource, ByteInput {
    private val stream = nativeHeap.alloc<z_stream>()
    private val input = ByteArray(INPUT)
    private val pinned: Pinned<ByteArray> = input.pin()
    private val bounce = ByteArray(INPUT)
    private var membersRead = 0
    private var inMember = false
    private var finished = false
    private var closed = false
    private var failure: DumpFormatException? = null

    init {
        stream.next_in = null
        stream.avail_in = 0u
        stream.zalloc = null
        stream.zfree = null
        stream.opaque = null
        val started = inflateInit2_(stream.ptr, GZIP_WINDOW_BITS, ZLIB_VERSION, sizeOf<z_stream>().convert())
        if (started != Z_OK) {
            pinned.unpin()
            nativeHeap.free(stream)
            error("zlib could not start inflating: $started")
        }
    }

    override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
        if (byteCount == 0L) return 0
        val count = read(bounce, 0, minOf(byteCount, INPUT.toLong()).toInt())
        if (count == 0) return -1
        sink.write(bounce, 0, count)
        return count.toLong()
    }

    override fun read(into: ByteArray, offset: Int, length: Int): Int {
        check(!closed) { "the source is closed" }
        failure?.let { throw it }
        if (length == 0 || finished) return 0
        var produced = 0
        try {
            into.usePinned { output ->
                stream.next_out = output.addressOf(offset).reinterpret()
                stream.avail_out = length.convert()
                try {
                    while (stream.avail_out > 0u && !finished) inflateSome()
                } finally {
                    produced = length - stream.avail_out.toInt()
                    stream.next_out = null
                }
            }
        } catch (e: DumpFormatException) {
            if (produced == 0) throw e
            failure = e
        }
        return produced
    }

    /** Inflates what input there is into the output, taking more input first if none is left. */
    private fun inflateSome() {
        if (stream.avail_in == 0u && !refill()) return
        inMember = true
        when (val code = inflate(stream.ptr, Z_NO_FLUSH)) {
            Z_OK,
            Z_BUF_ERROR -> Unit
            Z_STREAM_END -> {
                membersRead += 1
                inMember = false
                inflateReset(stream.ptr)
            }
            else -> refused(code)
        }
    }

    /** Hands zlib the next compressed bytes, saying whether there were any; at the end, ends the data. */
    private fun refill(): Boolean {
        val count = compressed.read(input, 0, INPUT)
        if (count == 0) {
            if (membersRead == 0 && !inMember) truncated("a gzip header")
            if (inMember) truncated("a gzip stream")
            finished = true
            return false
        }
        stream.next_in = pinned.addressOf(0).reinterpret<UByteVar>()
        stream.avail_in = count.convert()
        return true
    }

    private fun refused(code: Int): Nothing {
        val message = stream.msg?.toKString() ?: "zlib refused the data with code $code"
        if (message.startsWith("incorrect data check") || message.startsWith("incorrect length check")) {
            badChecksum("a gzip stream's trailer is wrong")
        }
        corrupt(message)
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            compressed.close()
        } finally {
            inflateEnd(stream.ptr)
            pinned.unpin()
            nativeHeap.free(stream)
        }
    }
}
