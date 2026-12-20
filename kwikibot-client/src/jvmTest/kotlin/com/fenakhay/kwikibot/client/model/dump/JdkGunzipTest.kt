package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import kotlinx.io.write

/** The JDK's gzip reader as the dump readers use it: on damage, on a failing file, and at a file's end. */
class JdkGunzipTest {

    private fun gzip(text: String): ByteArray =
        ByteArrayOutputStream()
            .also { out -> GZIPOutputStream(out).use { it.write(text.encodeToByteArray()) } }
            .toByteArray()

    private fun source(bytes: ByteArray) = Buffer().apply { write(bytes) }

    @Test
    fun `a stream over a source says more is to come until the source is spent`() {
        val stream = TruthfulStream(source(byteArrayOf(1, 2)))

        stream.available() shouldBe 1
        stream.read() shouldBe 1
        stream.read() shouldBe 2
        stream.available() shouldBe 0
    }

    @Test
    fun `compressed data that cannot be inflated is refused as bad data`() {
        val header = gzip("").copyOf(10)
        val badStoredBlock = byteArrayOf(0x01, 1, 0, 0, 0)

        val refused =
            assertFailsWith<DumpFormatException> {
                gunzipping(source(header + badStoredBlock + ByteArray(8))).buffered().use {
                    it.readByteArray()
                }
            }

        refused.code shouldBe DumpFormatException.Code.BAD_DATA
    }

    @Test
    fun `what was inflated before a bad trailer is handed on and the trailer refused on the next read`() {
        val whole = gzip("hello ".repeat(100))
        val damaged = whole.copyOf().also { it[it.size - 8] = (it[it.size - 8].toInt() xor 1).toByte() }
        val input = gunzippedBytes(source(damaged))
        val into = ByteArray(10_000)

        input.read(into, 0, into.size) shouldBe 600
        assertFailsWith<DumpFormatException> { input.read(into, 0, into.size) }.code shouldBe
            DumpFormatException.Code.BAD_CHECKSUM
    }

    @Test
    fun `a file that fails to be read fails with its own failure`() {
        val failing =
            object : RawSource {
                override fun readAtMostTo(sink: Buffer, byteCount: Long): Long = throw IOException()

                override fun close() = Unit
            }

        assertFailsWith<IOException> { gunzipping(failing).buffered().use { it.readByteArray() } }
            .message shouldBe null
    }
}
