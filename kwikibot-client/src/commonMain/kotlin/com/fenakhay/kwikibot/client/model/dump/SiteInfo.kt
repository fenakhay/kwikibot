package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.Compression
import com.fenakhay.kwikibot.client.model.DumpNamespace
import com.fenakhay.kwikibot.client.model.DumpSiteInfo
import com.fenakhay.kwikibot.model.title.TitleCase
import kotlinx.io.RawSource

private const val PROLOGUE_PIECE = 1 shl 16

/** The most of a dump read looking for its siteinfo: far more than any wiki's, and little to hold. */
internal const val MAX_PROLOGUE = 16 shl 20

private val SITEINFO_CLOSE = "</siteinfo>".encodeToByteArray()
private val PAGE_OPEN = "<page".encodeToByteArray()
private val DUMP_OPEN = "<mediawiki".encodeToByteArray()
private val DUMP_CLOSE = "</mediawiki>".encodeToByteArray()
private val NAMESPACE_OPEN = "<namespace ".encodeToByteArray()
private val NAMESPACE_CLOSE = "</namespace>".encodeToByteArray()
private val VERSION = attributeKey("version")
private val LANGUAGE = attributeKey("xml:lang")
private val KEY = attributeKey("key")
private val CASE = attributeKey("case")

/**
 * The siteinfo of the dump in [source], compressed as [compression] says, or `null` if the dump has none
 * before its first page. Reads no further than that, and closes [source].
 *
 * @throws DumpFormatException if the dump ends first, is not UTF-8, has a DTD, or runs past [maxPrologue]
 *   without a page or the end of its siteinfo.
 */
internal fun readSiteInfo(
    source: RawSource,
    compression: Compression,
    maxPrologue: Int = MAX_PROLOGUE,
): DumpSiteInfo? =
    decompressing(source, compression).use { input ->
        val reader = PieceReader(input)
        val piece = ByteArray(PROLOGUE_PIECE)
        var bytes = ByteArray(PROLOGUE_PIECE)
        var length = 0
        var done = false
        while (!done) {
            val count = reader.read(piece)
            if (count == 0) {
                val complete =
                    indexOf(bytes, PAGE_OPEN, 0, length) >= 0 || indexOf(bytes, DUMP_CLOSE, 0, length) >= 0
                if (!complete) truncated("the siteinfo")
                done = true
            } else {
                if (length + count > bytes.size) bytes = bytes.copyOf(maxOf(bytes.size * 2, length + count))
                piece.copyInto(bytes, length, 0, count)
                val searchFrom = maxOf(0, length - SITEINFO_CLOSE.size)
                length += count
                val end = indexOf(bytes, SITEINFO_CLOSE, searchFrom, length)
                if (end >= 0) length = end + SITEINFO_CLOSE.size
                done = end >= 0 || indexOf(bytes, PAGE_OPEN, searchFrom, length) >= 0
                if (!done && length > maxPrologue) {
                    corrupt("this dump says nothing of a page within $maxPrologue bytes")
                }
            }
        }
        checkPrologue(bytes, length)
        parseSiteInfo(bytes, length)
    }

/** Refuses a prologue with a DTD or in an encoding other than UTF-8, as a read of the pages would. */
private fun checkPrologue(bytes: ByteArray, length: Int) {
    val page = indexOf(bytes, PAGE_OPEN, 0, length)
    val end = if (page < 0) length else page
    PageSplitter().feed(bytes, end) {}
}

private fun parseSiteInfo(bytes: ByteArray, length: Int): DumpSiteInfo? {
    val firstPage = indexOf(bytes, PAGE_OPEN, 0, length).let { if (it < 0) length else it }
    val open = indexOf(bytes, "<siteinfo>".encodeToByteArray(), 0, firstPage)
    if (open < 0) return null
    val close = indexOf(bytes, SITEINFO_CLOSE, open, length)
    if (close < 0) truncated("the siteinfo")

    val dumpTag = indexOf(bytes, DUMP_OPEN, 0, open)
    val dumpTagEnd = if (dumpTag < 0) -1 else indexOf(bytes, byteArrayOf('>'.code.toByte()), dumpTag, open)

    fun element(name: String): String? {
        val start = indexOf(bytes, "<$name>".encodeToByteArray(), open, close)
        if (start < 0) return null
        val valueStart = start + name.length + 2
        val valueEnd = indexOf(bytes, "</$name>".encodeToByteArray(), valueStart, close)
        if (valueEnd < 0) corrupt("the siteinfo's <$name> is not closed")
        return textOf(bytes, valueStart, valueEnd)
    }

    return DumpSiteInfo(
        siteName = element("sitename"),
        dbName = element("dbname"),
        base = element("base"),
        generator = element("generator"),
        case = element("case")?.let(::titleCase),
        namespaces = namespaces(bytes, open, close),
        schemaVersion = if (dumpTagEnd < 0) null else attribute(bytes, dumpTag, dumpTagEnd, VERSION),
        language = if (dumpTagEnd < 0) null else attribute(bytes, dumpTag, dumpTagEnd, LANGUAGE),
    )
}

private fun namespaces(bytes: ByteArray, from: Int, to: Int): List<DumpNamespace> = buildList {
    var at = indexOf(bytes, NAMESPACE_OPEN, from, to)
    while (at >= 0) {
        val tagEnd = indexOf(bytes, byteArrayOf('>'.code.toByte()), at, to)
        if (tagEnd < 0) corrupt("a namespace in the siteinfo is not closed")
        val key =
            attribute(bytes, at, tagEnd, KEY)?.trim()?.toIntOrNull()
                ?: corrupt("a namespace in the siteinfo has no number")
        val case = attribute(bytes, at, tagEnd, CASE)?.let(::titleCase)
        val name =
            if (bytes[tagEnd - 1] == '/'.code.toByte()) {
                ""
            } else {
                val nameEnd = indexOf(bytes, NAMESPACE_CLOSE, tagEnd + 1, to)
                if (nameEnd < 0) corrupt("a namespace in the siteinfo is not closed")
                textOf(bytes, tagEnd + 1, nameEnd)
            }
        add(DumpNamespace(key, case, name))
        at = indexOf(bytes, NAMESPACE_OPEN, tagEnd, to)
    }
}

private fun titleCase(name: String): TitleCase? =
    when (name.trim()) {
        "first-letter" -> TitleCase.FIRST_LETTER
        "case-sensitive" -> TitleCase.CASE_SENSITIVE
        else -> null
    }
