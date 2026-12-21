@file:Suppress(
    "MagicNumber",
    "TooManyFunctions",
    "LoopWithTooManyJumpStatements",
    "LongMethod",
    "CyclomaticComplexMethod",
    "ReturnCount",
    "ComplexCondition",
)

package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import com.fenakhay.kwikibot.model.MwTimestamp

private val PAGE = "page".encodeToByteArray()
private val REVISION = "revision".encodeToByteArray()
private val DUMP = "mediawiki".encodeToByteArray()
private val NS_OPEN = "<ns>".encodeToByteArray()
private val NS_CLOSE = "</ns>".encodeToByteArray()
private val DTD = "!DOCTYPE".encodeToByteArray()
private val XML_DECLARATION = "<?xml".encodeToByteArray()
private val DECLARATION_END = "?>".encodeToByteArray()
private val ENCODING = "encoding".encodeToByteArray()
private val UTF8_ENCODINGS = setOf("utf-8", "utf8", "us-ascii", "ascii")

private const val LESS = '<'.code.toByte()
private const val GREATER = '>'.code.toByte()
private const val SLASH = '/'.code.toByte()
private const val DOUBLE_QUOTE = '"'.code.toByte()
private const val SINGLE_QUOTE = '\''.code.toByte()
private const val AMPERSAND = '&'.code.toByte()
private const val BANG = '!'.code.toByte()
private const val QUESTION = '?'.code.toByte()
private const val CARRIAGE_RETURN = '\r'.code.toByte()

private const val NO_MATCH = -1
private const val INCOMPLETE = -2
private const val MAX_DECLARATION = 1 shl 12

/**
 * The most of a page that is held to parse it: its first revision and what comes before.
 *
 * MediaWiki keeps a revision's text in a column of 16 MiB at most, and escaping can make that six times
 * longer. Anything larger than this is no page, and refusing it keeps a small crafted file from filling the
 * heap.
 */
private const val MAX_PAGE = 1 shl 28

/** Where [pattern] first appears in [bytes] between [from] and [to], or -1. */
internal fun indexOf(bytes: ByteArray, pattern: ByteArray, from: Int, to: Int): Int {
    val first = pattern[0]
    val last = to - pattern.size
    var index = from
    while (index <= last) {
        if (bytes[index] == first) {
            var matched = 1
            while (matched < pattern.size && bytes[index + matched] == pattern[matched]) matched++
            if (matched == pattern.size) return index
        }
        index++
    }
    return -1
}

/**
 * Cuts a stream of XML into the bytes of its pages, without decoding any of it.
 *
 * A dump escapes `<` in text, so the tags that open and close a page mark real boundaries and a page can be
 * cut out by searching. That is what lets separate threads parse separate pages. What is handed on for a page
 * runs from `<page>` to the end of the one revision it stands for, as that is all [parsePage] reads: the
 * first, the latest, or each in turn, as [revisions] says. One revision at most is held, beside a copy of
 * what comes before the first, so a full-history dump takes no more memory than any other. MediaWiki writes
 * no CDATA sections; a dump from elsewhere with `</page>` inside one would be cut wrongly.
 *
 * @param maxPage the most of a page to hold before refusing it.
 * @param revisions which revisions of a page to hand on.
 * @param namespaces the namespaces whose pages are wanted, or every one when it is empty. Only
 *   [DumpRevisions.LATEST] and [DumpRevisions.ALL] read a page's namespace here, to pass over the revisions
 *   of a page not wanted; [parsePage] filters the rest.
 * @param fragment whether the XML is a run of pages cut from a dump, as one stream of a multistream dump is,
 *   which may end without the dump's closing tag.
 * @param carries where the splitter takes a new array for what it keeps, when the pages it handed on as
 *   ranges of its array are still to be read elsewhere; without it, it moves what it keeps to the start of
 *   the same array, which suits a reader that is done with each page before the next is cut out.
 */
internal class PageSplitter(
    private val maxPage: Int = MAX_PAGE,
    private val revisions: DumpRevisions = DumpRevisions.FIRST,
    private val namespaces: Set<Int> = emptySet(),
    private val fragment: Boolean = false,
    private val carries: Carries? = null,
) {
    private var carry = ByteArray(1 shl 16)
    private var rangesHandedOn = false
    private var length = 0
    private var searched = 0
    private var state = State.OUTSIDE
    private var pageStart = 0
    private var firstRevision: ByteArray? = null
    private var header: ByteArray? = null
    private var revisionStart = 0
    private var latestStart = 0
    private var latestEnd = 0
    private var revisionsSeen = 0
    private var finished = false
    private var seenPrologue = false
    private var declarationRead = false

    private enum class State {
        OUTSIDE,
        IN_PAGE,
        PAST_FIRST_REVISION,
        IN_REVISION,
        BETWEEN_REVISIONS,
        SKIPPING_PAGE,
    }

    /** Where the page [next] last gave starts in the array it gave. */
    @PublishedApi internal var pageFrom: Int = 0

    /** Where the page [next] last gave ends in the array it gave. */
    @PublishedApi internal var pageTo: Int = 0

    /**
     * Takes the next [count] bytes of the XML, and hands on each page that is now whole, in an array of its
     * own.
     */
    inline fun feed(bytes: ByteArray, count: Int, page: (ByteArray) -> Unit) {
        feedRanges(bytes, count) { array, from, to ->
            page(if (keeps(array)) array.copyOfRange(from, to) else array)
        }
    }

    /**
     * Takes the next [count] bytes of the XML, and hands on each page that is now whole as a range of an
     * array, which may be the one the splitter keeps its bytes in. Such a range is only good until [page]
     * returns, and [parsePage] may rewrite it, but nothing else in the array.
     */
    inline fun feedRanges(bytes: ByteArray, count: Int, page: (ByteArray, Int, Int) -> Unit) {
        append(bytes, count)
        handOn(page)
    }

    /**
     * Reads up to [PIECE] bytes from [input] straight into the array the splitter keeps its bytes in, and
     * hands on each page that is now whole, as [feedRanges] does. Says whether any bytes came.
     */
    inline fun read(input: ByteInput, page: (ByteArray, Int, Int) -> Unit): Boolean {
        if (readFrom(input) == 0) return false
        handOn(page)
        return true
    }

    @PublishedApi
    internal inline fun handOn(page: (ByteArray, Int, Int) -> Unit) {
        while (true) {
            val array = next() ?: break
            page(array, pageFrom, pageTo)
        }
        compact()
    }

    /** Whether [array] is the one the splitter keeps its bytes in, which it writes over as more arrives. */
    @PublishedApi internal fun keeps(array: ByteArray): Boolean = array === carry

    @PublishedApi
    internal fun readFrom(input: ByteInput): Int {
        if (length + PIECE > carry.size) carry = carry.copyOf(maxOf(carry.size * 2, length + PIECE))
        val count = input.read(carry, length, PIECE)
        length += count
        return count
    }

    /** Gives the range from [from] to [to] of the array the bytes are kept in as the next page. */
    private fun range(from: Int, to: Int): ByteArray {
        rangesHandedOn = true
        pageFrom = from
        pageTo = to
        return carry
    }

    /** Gives [bytes] whole as the next page. */
    private fun whole(bytes: ByteArray): ByteArray {
        pageFrom = 0
        pageTo = bytes.size
        return bytes
    }

    /**
     * Says the XML has ended.
     *
     * @throws DumpFormatException if it ended before the dump did.
     */
    fun finish() {
        if (state != State.OUTSIDE) truncated("a page")
        if (!finished && !fragment) truncated("the dump's last page")
    }

    @PublishedApi
    internal fun append(bytes: ByteArray, count: Int) {
        if (length + count > carry.size) carry = carry.copyOf(maxOf(carry.size * 2, length + count))
        bytes.copyInto(carry, length, 0, count)
        length += count
    }

    @PublishedApi
    internal fun next(): ByteArray? {
        if (!declarationRead && !readDeclaration()) return null
        while (true) {
            val at = nextLess(carry, searched, length)
            if (at < 0) {
                searched = length
                refuseIfTooLong()
                return null
            }
            val result =
                when (state) {
                    State.OUTSIDE -> outside(at)
                    State.IN_PAGE -> inPage(at)
                    State.PAST_FIRST_REVISION -> pastFirstRevision(at)
                    State.IN_REVISION -> inRevision(at)
                    State.BETWEEN_REVISIONS -> betweenRevisions(at)
                    State.SKIPPING_PAGE -> skippingPage(at)
                }
            if (result === WAIT) {
                searched = at
                refuseIfTooLong()
                return null
            }
            if (result != null) return result
        }
    }

    /** The page this tag makes whole, or [WAIT] until more has arrived, or `null` if it makes none. */
    private fun outside(at: Int): ByteArray? {
        if (!seenPrologue) {
            val dtd = startsWith(carry, at + 1, length, DTD) ?: return WAIT
            if (dtd) corrupt("this dump has a DTD, which is refused")
        }
        val open = tagEnd(at, PAGE, closing = false)
        if (open == INCOMPLETE) return WAIT
        if (open == NO_MATCH) {
            val close = tagEnd(at, DUMP, closing = true)
            if (close == INCOMPLETE) return WAIT
            if (close != NO_MATCH) finished = true
            searched = at + 1
            return null
        }
        seenPrologue = true
        searched = open
        if (carry[open - 2] == SLASH) return range(at, open)
        pageStart = at
        header = null
        revisionsSeen = 0
        state = State.IN_PAGE
        return null
    }

    private fun inPage(at: Int): ByteArray? {
        val close = tagEnd(at, PAGE, closing = true)
        if (close == INCOMPLETE) return WAIT
        if (close != NO_MATCH) {
            state = State.OUTSIDE
            searched = close
            return range(pageStart, close)
        }
        if (revisions != DumpRevisions.FIRST) return firstRevisionOpens(at)
        val revision = tagEnd(at, REVISION, closing = true)
        if (revision == INCOMPLETE) return WAIT
        if (revision != NO_MATCH) {
            firstRevision = carry.copyOfRange(pageStart, revision)
            state = State.PAST_FIRST_REVISION
            searched = revision
            return null
        }
        searched = at + 1
        return null
    }

    /** Where a page's first `<revision>` starts, when every revision or the latest is wanted. */
    private fun firstRevisionOpens(at: Int): ByteArray? {
        val open = tagEnd(at, REVISION, closing = false)
        if (open == INCOMPLETE) return WAIT
        if (open == NO_MATCH) {
            searched = at + 1
            return null
        }
        searched = open
        if (!wanted(at)) {
            state = State.SKIPPING_PAGE
            return null
        }
        revisionStart = at
        state = State.IN_REVISION
        return null
    }

    /** Whether the page whose header ends at [headerEnd] is in a namespace asked for. */
    private fun wanted(headerEnd: Int): Boolean {
        if (namespaces.isEmpty()) return true
        val open = indexOf(carry, NS_OPEN, pageStart, headerEnd)
        if (open < 0) return 0 in namespaces
        val close = indexOf(carry, NS_CLOSE, open, headerEnd)
        if (close < 0) return true
        val namespace = carry.decodeToString(open + NS_OPEN.size, close).trim().toIntOrNull() ?: 0
        return namespace in namespaces
    }

    private fun inRevision(at: Int): ByteArray? {
        val close = tagEnd(at, REVISION, closing = true)
        if (close == INCOMPLETE) return WAIT
        if (close == NO_MATCH) {
            searched = at + 1
            return null
        }
        searched = close
        state = State.BETWEEN_REVISIONS
        revisionsSeen++
        if (revisions == DumpRevisions.LATEST) {
            latestStart = revisionStart
            latestEnd = close
            return null
        }
        val held = header
        if (held != null) return whole(held + carry.copyOfRange(revisionStart, close))
        header = carry.copyOfRange(pageStart, revisionStart)
        return range(pageStart, close)
    }

    private fun betweenRevisions(at: Int): ByteArray? {
        val close = tagEnd(at, PAGE, closing = true)
        if (close == INCOMPLETE) return WAIT
        if (close != NO_MATCH) {
            state = State.OUTSIDE
            searched = close
            if (revisions == DumpRevisions.ALL) return null
            val held = header ?: return range(pageStart, latestEnd)
            return whole(held + carry.copyOfRange(latestStart, latestEnd))
        }
        val open = tagEnd(at, REVISION, closing = false)
        if (open == INCOMPLETE) return WAIT
        if (open == NO_MATCH) {
            searched = at + 1
            return null
        }
        if (header == null) header = carry.copyOfRange(pageStart, latestStart)
        revisionStart = at
        searched = open
        state = State.IN_REVISION
        return null
    }

    private fun skippingPage(at: Int): ByteArray? {
        val close = tagEnd(at, PAGE, closing = true)
        if (close == INCOMPLETE) return WAIT
        if (close == NO_MATCH) {
            searched = at + 1
            return null
        }
        state = State.OUTSIDE
        searched = close
        return null
    }

    /** Where what is still needed starts: the page, the revision being held, or where the search reached. */
    private fun keepFrom(): Int =
        when (state) {
            State.IN_PAGE -> pageStart
            State.IN_REVISION -> if (header == null) pageStart else revisionStart
            State.BETWEEN_REVISIONS ->
                when {
                    revisions != DumpRevisions.LATEST -> searched
                    header == null -> pageStart
                    else -> latestStart
                }
            else -> searched
        }

    private fun pastFirstRevision(at: Int): ByteArray? {
        val close = tagEnd(at, PAGE, closing = true)
        if (close == INCOMPLETE) return WAIT
        if (close == NO_MATCH) {
            searched = at + 1
            return null
        }
        val page = firstRevision!!
        firstRevision = null
        state = State.OUTSIDE
        searched = close
        return whole(page)
    }

    /**
     * Where the scan of a tag still waiting for its `>` stopped, so more input resumes it, not restarts it.
     */
    private var waitingFrom = -1
    private var waitingAt = -1
    private var waitingQuote: Byte = 0

    /**
     * Past the `>` of the tag at [at] if it is the one named, [NO_MATCH] if it is another, or [INCOMPLETE] if
     * what has arrived does not say yet. A tag still incomplete is scanned on from where the last look
     * stopped, so a long one costs one pass however many pieces it arrives in.
     */
    private fun tagEnd(at: Int, name: ByteArray, closing: Boolean): Int {
        var index = at + 1
        if (closing) {
            if (index >= length) return INCOMPLETE
            if (carry[index] != SLASH) return NO_MATCH
            index++
        }
        val named = startsWith(carry, index, length, name) ?: return INCOMPLETE
        if (!named) return NO_MATCH
        index += name.size
        if (index >= length) return INCOMPLETE
        val after = carry[index]
        if (after != GREATER && !isSpace(after) && (closing || after != SLASH)) return NO_MATCH

        val from = index
        var quote: Byte = 0
        if (waitingFrom == from) {
            index = waitingAt
            quote = waitingQuote
        }
        while (index < length) {
            val byte = carry[index]
            when {
                quote != 0.toByte() -> if (byte == quote) quote = 0
                byte == '"'.code.toByte() || byte == '\''.code.toByte() -> quote = byte
                byte == GREATER -> {
                    waitingFrom = -1
                    return index + 1
                }
            }
            index++
        }
        waitingFrom = from
        waitingAt = index
        waitingQuote = quote
        return INCOMPLETE
    }

    private fun refuseIfTooLong() {
        val held = length - minOf(keepFrom(), length) + (header?.size ?: 0)
        if (held > maxPage) corrupt("a page of this dump is longer than any page can be")
    }

    /** Refuses a dump that says it is not in UTF-8. Says whether enough has arrived to tell. */
    private fun readDeclaration(): Boolean {
        if (length < XML_DECLARATION.size + 3) return false
        if (carry[0] == 0xFE.toByte() || carry[0] == 0xFF.toByte()) {
            corrupt("this dump is in UTF-16, and only UTF-8 is read")
        }
        val start = if (carry[0] == 0xEF.toByte()) 3 else 0
        if (startsWith(carry, start, length, XML_DECLARATION) == true) {
            val end = indexOf(carry, DECLARATION_END, start, length)
            if (end < 0 && length < MAX_DECLARATION) return false
            if (end >= 0) refuseEncoding(start + XML_DECLARATION.size, end)
        }
        declarationRead = true
        return true
    }

    private fun refuseEncoding(from: Int, to: Int) {
        val named = indexOf(carry, ENCODING, from, to)
        if (named < 0) return
        var index = named + ENCODING.size
        while (index < to && (isSpace(carry[index]) || carry[index] == '='.code.toByte())) index++
        if (index >= to) return
        val quote = carry[index]
        val end = (index + 1 until to).firstOrNull { carry[it] == quote } ?: return
        val encoding = carry.decodeToString(index + 1, end)
        if (encoding.lowercase() !in UTF8_ENCODINGS) {
            corrupt("this dump says it is in $encoding, and only UTF-8 is read")
        }
    }

    @PublishedApi
    internal fun compact() {
        val keepFrom = minOf(keepFrom(), length)
        val elsewhere = carries
        if (elsewhere != null && rangesHandedOn) {
            val kept = length - keepFrom
            val next = elsewhere.replace(carry, kept + PIECE)
            carry.copyInto(next, 0, keepFrom, length)
            carry = next
            rangesHandedOn = false
        } else {
            if (keepFrom == 0) return
            carry.copyInto(carry, 0, keepFrom, length)
        }
        val kept = length - keepFrom
        length = kept
        searched -= keepFrom
        pageStart -= keepFrom
        revisionStart -= keepFrom
        latestStart -= keepFrom
        latestEnd -= keepFrom
        if (waitingFrom >= keepFrom) {
            waitingFrom -= keepFrom
            waitingAt -= keepFrom
        } else {
            waitingFrom = -1
        }
    }

    private companion object {
        /** What says more input is needed, compared only by identity. */
        private val WAIT = ByteArray(0)
    }
}

/** Where a [PageSplitter] takes the arrays it keeps its bytes in, when it cannot write over the last one. */
internal fun interface Carries {
    /**
     * An array of [size] bytes or more to keep bytes in from now on, in place of [old], which the splitter
     * reads no more but whose ranges it handed on may still be read.
     */
    fun replace(old: ByteArray, size: Int): ByteArray
}

/** Whether [prefix] is at [at], or `null` if what has arrived before [to] does not say yet. */
private fun startsWith(bytes: ByteArray, at: Int, to: Int, prefix: ByteArray): Boolean? {
    for (offset in prefix.indices) {
        if (at + offset >= to) return null
        if (bytes[at + offset] != prefix[offset]) return false
    }
    return true
}

private fun isSpace(byte: Byte): Boolean =
    byte == ' '.code.toByte() ||
        byte == '\n'.code.toByte() ||
        byte == '\t'.code.toByte() ||
        byte == CARRIAGE_RETURN

/**
 * The page in [bytes], which run from `<page>` to `</page>`, or `null` if it is in no namespace in
 * [namespaces].
 *
 * A dump puts a page's namespace before its text, so a page not asked for is left before its text is looked
 * at, and nothing after the first revision is looked at at all.
 */
internal fun parsePage(bytes: ByteArray, namespaces: Set<Int>): DumpPage? =
    parsePage(bytes, 0, bytes.size, namespaces)

/**
 * The page in [bytes] from [start] to [end], as [parsePage] reads a whole array. Only that range is read, and
 * it may be rewritten as its text is resolved.
 */
internal fun parsePage(bytes: ByteArray, start: Int, end: Int, namespaces: Set<Int>): DumpPage? {
    var title = ""
    var namespace = 0
    var pageId = 0L
    var revisionId = 0L
    var text = ""
    var timestamp: kotlin.time.Instant? = null
    var contributor: String? = null
    var comment: String? = null
    var isRedirect = false
    var redirectTarget: String? = null
    var model: String? = null
    var format: String? = null
    var isMinor = false
    var parentId: Long? = null
    var sha1: String? = null
    var contributorId: Long? = null
    var isTextDeleted = false
    var isCommentDeleted = false
    var isContributorDeleted = false
    var inRevision = false
    var inContributor = false

    var position = start
    while (true) {
        val open = nextLess(bytes, position, end)
        if (open < 0) break
        val after = open + 1
        val mark = bytes[after]
        if (mark == BANG || mark == QUESTION) {
            position = skipDeclaration(bytes, after, end)
            continue
        }

        val close = tagEnd(bytes, after, end)
        val closing = mark == SLASH
        val nameStart = if (closing) after + 1 else after
        val selfClosed = bytes[close - 1] == SLASH
        var nameEnd = nameStart
        while (nameEnd < close && !isNameEnd(bytes[nameEnd])) nameEnd++
        position = close + 1
        val tag = tagOf(bytes, nameStart, nameEnd)

        if (closing) {
            if (tag == TAG_REVISION) break
            if (tag == TAG_CONTRIBUTOR) inContributor = false
            continue
        }

        when (tag) {
            TAG_REVISION -> {
                inRevision = true
                continue
            }
            TAG_CONTRIBUTOR -> {
                if (hasAttribute(bytes, nameEnd, close, DELETED)) isContributorDeleted = true
                if (!selfClosed) inContributor = true
                continue
            }
            TAG_MINOR -> {
                isMinor = true
                if (!selfClosed) position = skipElement(bytes, close + 1, end, nameStart, nameEnd)
                continue
            }
            TAG_REDIRECT -> {
                isRedirect = true
                redirectTarget = attribute(bytes, nameEnd, close, TITLE_ATTRIBUTE)
                continue
            }
            TAG_PAGE -> continue
            TAG_OTHER -> {
                if (!selfClosed) position = skipElement(bytes, close + 1, end, nameStart, nameEnd)
                continue
            }
        }

        val valueStart = close + 1
        val valueEnd = if (selfClosed) valueStart else elementEnd(bytes, valueStart, end, nameStart, nameEnd)
        when (tag) {
            TAG_TITLE -> title = textOf(bytes, valueStart, valueEnd)
            TAG_NS -> {
                namespace = intOf(bytes, valueStart, valueEnd) ?: 0
                if (namespaces.isNotEmpty() && namespace !in namespaces) return null
            }
            TAG_ID ->
                when {
                    inContributor -> contributorId = longOf(bytes, valueStart, valueEnd)
                    inRevision -> revisionId = longOf(bytes, valueStart, valueEnd) ?: 0L
                    else -> pageId = longOf(bytes, valueStart, valueEnd) ?: 0L
                }
            TAG_TIMESTAMP -> timestamp = MwTimestamp.parseOrNull(textOf(bytes, valueStart, valueEnd))
            TAG_USERNAME,
            TAG_IP -> contributor = textOf(bytes, valueStart, valueEnd)
            TAG_COMMENT -> {
                comment = textOf(bytes, valueStart, valueEnd)
                if (hasAttribute(bytes, nameEnd, close, DELETED)) isCommentDeleted = true
            }
            TAG_TEXT -> {
                text = textResolvedInPlace(bytes, valueStart, valueEnd)
                if (hasAttribute(bytes, nameEnd, close, DELETED)) isTextDeleted = true
            }
            TAG_MODEL -> model = textOf(bytes, valueStart, valueEnd)
            TAG_FORMAT -> format = textOf(bytes, valueStart, valueEnd)
            TAG_SHA1 -> sha1 = textOf(bytes, valueStart, valueEnd).ifEmpty { null }
            TAG_PARENTID -> parentId = longOf(bytes, valueStart, valueEnd)
        }
        position = if (selfClosed) valueStart else indexOfGreater(bytes, valueEnd, end) + 1
    }

    return DumpPage(
        title = title,
        namespace = namespace,
        pageId = pageId,
        revisionId = revisionId,
        text = text,
        timestamp = timestamp,
        contributor = contributor,
        comment = comment,
        isRedirect = isRedirect,
        redirectTarget = redirectTarget,
        model = model,
        format = format,
        isMinor = isMinor,
        parentId = parentId,
        sha1 = sha1,
        contributorId = contributorId,
        isTextDeleted = isTextDeleted,
        isCommentDeleted = isCommentDeleted,
        isContributorDeleted = isContributorDeleted,
    )
}

private const val CDATA_OPEN = "<![CDATA["

private val DELETED = "deleted=".encodeToByteArray()

private val QUOT = "&quot;".encodeToByteArray()
private val AMP = "&amp;".encodeToByteArray()
private val LT = "&lt;".encodeToByteArray()
private val GT = "&gt;".encodeToByteArray()
private val APOS = "&apos;".encodeToByteArray()

private val TITLE_ATTRIBUTE = attributeKey("title")

/** What [attribute] looks for to find the attribute [name]: its name and the `=` after it. */
internal fun attributeKey(name: String): ByteArray = "$name=".encodeToByteArray()

private const val TAG_OTHER = 0
private const val TAG_PAGE = 1
private const val TAG_REVISION = 2
private const val TAG_CONTRIBUTOR = 3
private const val TAG_MINOR = 4
private const val TAG_REDIRECT = 5
private const val TAG_TITLE = 6
private const val TAG_NS = 7
private const val TAG_ID = 8
private const val TAG_TIMESTAMP = 9
private const val TAG_USERNAME = 10
private const val TAG_IP = 11
private const val TAG_COMMENT = 12
private const val TAG_TEXT = 13
private const val TAG_MODEL = 14
private const val TAG_FORMAT = 15
private const val TAG_SHA1 = 16
private const val TAG_PARENTID = 17

/** The names of the tags [parsePage] reads, by their number. */
private val TAG_NAMES =
    arrayOf(
            "",
            "page",
            "revision",
            "contributor",
            "minor",
            "redirect",
            "title",
            "ns",
            "id",
            "timestamp",
            "username",
            "ip",
            "comment",
            "text",
            "model",
            "format",
            "sha1",
            "parentid",
        )
        .map { it.encodeToByteArray() }
        .toTypedArray()

/**
 * The number of the tag named between [start] and [end], or [TAG_OTHER] for one [parsePage] does not read.
 * Its length and a letter of it narrow it to one name, which is then compared whole.
 */
private fun tagOf(bytes: ByteArray, start: Int, end: Int): Int {
    val tag =
        when (end - start) {
            2 ->
                when (bytes[start + 1].toInt()) {
                    's'.code -> TAG_NS
                    'd'.code -> TAG_ID
                    'p'.code -> TAG_IP
                    else -> TAG_OTHER
                }
            4 ->
                when (bytes[start].toInt()) {
                    't'.code -> TAG_TEXT
                    'p'.code -> TAG_PAGE
                    's'.code -> TAG_SHA1
                    else -> TAG_OTHER
                }
            5 ->
                when (bytes[start].toInt()) {
                    't'.code -> TAG_TITLE
                    'm'.code -> if (bytes[start + 2].toInt() == 'n'.code) TAG_MINOR else TAG_MODEL
                    else -> TAG_OTHER
                }
            6 -> TAG_FORMAT
            7 -> TAG_COMMENT
            8 ->
                when (bytes[start].toInt()) {
                    'r'.code -> if (bytes[start + 2].toInt() == 'v'.code) TAG_REVISION else TAG_REDIRECT
                    'u'.code -> TAG_USERNAME
                    'p'.code -> TAG_PARENTID
                    else -> TAG_OTHER
                }
            9 -> TAG_TIMESTAMP
            11 -> TAG_CONTRIBUTOR
            else -> TAG_OTHER
        }
    return if (tag != TAG_OTHER && matches(bytes, start, TAG_NAMES[tag])) tag else TAG_OTHER
}

/**
 * The whole number between [start] and [end], as `textOf(…).trim().toLongOrNull()` reads it. Plain ASCII
 * digits with ASCII spaces around them, which is every number a dump writes, are read straight from the
 * bytes; anything else is left to that.
 */
private fun longOf(bytes: ByteArray, start: Int, end: Int): Long? {
    var index = start
    while (index < end && isBlank(bytes[index])) index++
    val first = index
    var value = 0L
    while (index < end) {
        val digit = bytes[index] - ZERO
        if (digit !in 0..9) break
        value = value * 10 + digit
        index++
    }
    val digits = index - first
    while (index < end && isBlank(bytes[index])) index++
    if (index < end || digits == 0 || digits > MAX_LONG_DIGITS) {
        return textOf(bytes, start, end).trim().toLongOrNull()
    }
    return value
}

/** The whole number between [start] and [end], as `textOf(…).trim().toIntOrNull()` reads it. */
private fun intOf(bytes: ByteArray, start: Int, end: Int): Int? {
    val value = longOf(bytes, start, end) ?: return null
    return if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else null
}

private const val ZERO = '0'.code.toByte()

/** The most digits a [Long] always holds. */
private const val MAX_LONG_DIGITS = 18

/** Whether [byte] is a space, a tab or a line feed, which `trim` takes off a number. */
private fun isBlank(byte: Byte): Boolean =
    byte == ' '.code.toByte() || byte == '\n'.code.toByte() || byte == '\t'.code.toByte()

/** Whether [name] is at [start]. */
private fun matches(bytes: ByteArray, start: Int, name: ByteArray): Boolean {
    for (index in name.indices) if (bytes[start + index] != name[index]) return false
    return true
}

private fun nextLess(bytes: ByteArray, from: Int, to: Int): Int {
    var index = from
    while (index < to) {
        if (bytes[index] == LESS) return index
        index++
    }
    return -1
}

/**
 * The first `>` from [from] up to [to], or a format error for a tag that runs on past [to]. Every range
 * [parsePage] reads ends with one; the bound keeps a scan inside the page and lets the loop run faster.
 */
internal fun indexOfGreater(bytes: ByteArray, from: Int, to: Int): Int {
    var index = from
    while (index < to) {
        if (bytes[index] == GREATER) return index
        index++
    }
    truncated("a tag")
}

private fun isNameEnd(byte: Byte): Boolean =
    byte <= ' '.code.toByte() && byte >= 0 || byte == SLASH || byte == GREATER

/** The `>` closing the tag whose name starts at [from], passing over any `>` inside a quoted attribute. */
private fun tagEnd(bytes: ByteArray, from: Int, to: Int): Int {
    var index = from
    var quote: Byte = 0
    while (index < to) {
        val byte = bytes[index]
        when {
            quote != 0.toByte() -> if (byte == quote) quote = 0
            byte == '"'.code.toByte() || byte == '\''.code.toByte() -> quote = byte
            byte == GREATER -> return index
        }
        index++
    }
    truncated("a tag")
}

/** Past a comment, or refuses a DTD. */
private fun skipDeclaration(bytes: ByteArray, from: Int, to: Int): Int {
    if (bytes[from] == BANG && bytes[from + 1] == '-'.code.toByte()) {
        val close = indexOf(bytes, "-->".encodeToByteArray(), from, to)
        if (close < 0) truncated("a comment")
        return close + 3
    }
    if (bytes[from] == QUESTION) return indexOfGreater(bytes, from, to) + 1
    corrupt("a page has a declaration in it, which is refused")
}

private fun skipElement(bytes: ByteArray, from: Int, to: Int, nameStart: Int, nameEnd: Int): Int =
    indexOfGreater(bytes, elementEnd(bytes, from, to, nameStart, nameEnd), to) + 1

/** Where the closing tag of the element named by that range starts, at or after [from]. */
private fun elementEnd(bytes: ByteArray, from: Int, to: Int, nameStart: Int, nameEnd: Int): Int {
    var index = from
    val length = nameEnd - nameStart
    while (true) {
        index = nextLess(bytes, index, to)
        if (index < 0) truncated("an element")
        if (bytes[index + 1] == SLASH && index + 2 + length <= to) {
            var same = true
            for (offset in 0 until length) {
                if (bytes[index + 2 + offset] != bytes[nameStart + offset]) {
                    same = false
                    break
                }
            }
            if (same) return index
        }
        index++
    }
}

/** Whether the tag between [from] and [to] has the attribute [wanted] names, written as `name=`. */
private fun hasAttribute(bytes: ByteArray, from: Int, to: Int, wanted: ByteArray): Boolean {
    val found = indexOf(bytes, wanted, from, to)
    return found >= 0 && found + wanted.size < to
}

/**
 * The value of the attribute [key] names, made by [attributeKey], in the tag between [from] and [to].
 *
 * @throws DumpFormatException if the value is not in quotes closed within the tag, which XML requires and
 *   MediaWiki never fails to write.
 */
internal fun attribute(bytes: ByteArray, from: Int, to: Int, key: ByteArray): String? {
    val found = indexOf(bytes, key, from, to)
    if (found < 0) return null
    val quoteAt = found + key.size
    val quote = if (quoteAt < to) bytes[quoteAt] else GREATER
    if (quote != DOUBLE_QUOTE && quote != SINGLE_QUOTE) unquoted()
    var close = quoteAt + 1
    while (close < to && bytes[close] != quote) close++
    if (close == to) unquoted()
    return attributeText(bytes, quoteAt + 1, close)
}

private fun unquoted(): Nothing = corrupt("a tag has an attribute whose value is not in quotes")

/** The text in a range: UTF-8, with its line ends normalised and its entities and CDATA sections resolved. */
internal fun textOf(bytes: ByteArray, start: Int, end: Int): String {
    var plain = true
    var index = start
    while (index < end) {
        val byte = bytes[index]
        if (byte == AMPERSAND || byte == LESS || byte == CARRIAGE_RETURN) {
            plain = false
            break
        }
        index++
    }
    if (plain) return decodeUtf8(bytes, start, end)
    return decodeEntities(normaliseLineEnds(decodeUtf8(bytes, start, end)))
}

/**
 * The text in a range, as [textOf] gives it, with XML's five named entities resolved in [bytes] itself where
 * they are all there is to resolve, as in almost every page, so that the text is decoded once and not copied
 * again. The range has to belong to one page alone, and is not to be read again.
 *
 * Its loops count with `+= 1` where a branch would otherwise end in `read++`: Kotlin/Native boxes the value
 * of an increment left as the value of an `if` or `when`, which cost a third of a dump's reading there.
 */
private fun textResolvedInPlace(bytes: ByteArray, start: Int, end: Int): String {
    var index = start
    while (index < end) {
        val byte = bytes[index]
        if (byte == AMPERSAND || byte == LESS || byte == CARRIAGE_RETURN) break
        index++
    }
    if (index == end) return decodeUtf8(bytes, start, end)
    if (!onlyNamedEntities(bytes, index, end)) return textOf(bytes, start, end)
    var read = index
    var written = index
    while (read < end) {
        val byte = bytes[read]
        if (byte == AMPERSAND) {
            val first = bytes[read + 1]
            val second = bytes[read + 2]
            bytes[written++] = namedEntityByte(first, second)
            read += namedEntityLength(first, second)
        } else {
            bytes[written++] = byte
            read += 1
        }
    }
    return decodeUtf8(bytes, start, written)
}

/**
 * Whether all there is to resolve from [from] to [end] is named entities, with no line end to normalise.
 * Counts with `+= 1`, for the reason [textResolvedInPlace] gives.
 */
private fun onlyNamedEntities(bytes: ByteArray, from: Int, end: Int): Boolean {
    var index = from
    while (index < end) {
        when (bytes[index]) {
            LESS,
            CARRIAGE_RETURN -> return false
            AMPERSAND -> {
                val length = namedEntityLength(bytes, index, end)
                if (length == 0) return false
                index += length
            }
            else -> index += 1
        }
    }
    return true
}

/** How long the named entity at [at] is, from its `&` to its `;`, or 0 if it is not one of XML's five. */
private fun namedEntityLength(bytes: ByteArray, at: Int, end: Int): Int {
    if (at + 3 >= end) return 0
    val entity =
        when (bytes[at + 1].toInt()) {
            'l'.code -> LT
            'g'.code -> GT
            'q'.code -> QUOT
            'a'.code -> if (bytes[at + 2].toInt() == 'm'.code) AMP else APOS
            else -> return 0
        }
    return if (at + entity.size <= end && matches(bytes, at, entity)) entity.size else 0
}

/** How long a named entity already found whole is, told apart by the two letters after its `&`. */
private fun namedEntityLength(first: Byte, second: Byte): Int =
    when (first.toInt()) {
        'l'.code,
        'g'.code -> 4
        'q'.code -> 6
        else -> if (second.toInt() == 'm'.code) 5 else 6
    }

/** The byte a named entity stands for, told apart by the two letters after its `&`. */
private fun namedEntityByte(first: Byte, second: Byte): Byte =
    when (first) {
        'l'.code.toByte() -> LESS
        'g'.code.toByte() -> GREATER
        'q'.code.toByte() -> '"'.code.toByte()
        else -> if (second == 'm'.code.toByte()) AMPERSAND else '\''.code.toByte()
    }

/**
 * The value of an attribute: as [textOf], with the white space written out in it read as spaces, as XML says.
 */
private fun attributeText(bytes: ByteArray, start: Int, end: Int): String {
    val raw = normaliseLineEnds(decodeUtf8(bytes, start, end)).replace('\n', ' ').replace('\t', ' ')
    return if ('&' in raw) decodeEntities(raw) else raw
}

/** XML reads `\r\n` and a lone `\r` written in a document as `\n`. A reference to one stays what it says. */
private fun normaliseLineEnds(raw: String): String =
    if ('\r' in raw) raw.replace("\r\n", "\n").replace('\r', '\n') else raw

private fun decodeEntities(raw: String): String {
    val result = StringBuilder(raw.length)
    var index = 0
    var cdata = raw.indexOf(CDATA_OPEN)
    while (index < raw.length) {
        val ampersand = raw.indexOf('&', index)
        val next =
            when {
                ampersand < 0 -> cdata
                cdata < 0 -> ampersand
                else -> minOf(ampersand, cdata)
            }
        if (next < 0) {
            result.append(raw, index, raw.length)
            break
        }
        result.append(raw, index, next)
        if (next == cdata) {
            val close = raw.indexOf("]]>", next)
            if (close < 0) truncated("a CDATA section")
            result.append(raw, next + CDATA_OPEN.length, close)
            index = close + 3
            cdata = raw.indexOf(CDATA_OPEN, index)
        } else {
            val close = raw.indexOf(';', next)
            if (close < 0) corrupt("an entity is not closed")
            appendEntity(result, raw, next + 1, close)
            index = close + 1
        }
    }
    return result.toString()
}

private fun appendEntity(result: StringBuilder, raw: String, start: Int, end: Int) {
    val length = end - start
    val first = raw[start]
    when {
        length == 3 && first == 'a' && raw[start + 1] == 'm' && raw[start + 2] == 'p' -> result.append('&')
        length == 2 && first == 'l' && raw[start + 1] == 't' -> result.append('<')
        length == 2 && first == 'g' && raw[start + 1] == 't' -> result.append('>')
        else -> result.append(entity(raw.substring(start, end)))
    }
}

private fun entity(name: String): String =
    when {
        name == "quot" -> "\""
        name == "apos" -> "'"
        name.startsWith("#x") -> codePoint(digits(name.substring(2))?.toIntOrNull(16), name)
        name.startsWith("#") -> codePoint(digits(name.substring(1))?.toIntOrNull(), name)
        else -> corrupt("the entity &$name; is not one XML defines, and entities are not expanded")
    }

/** A reference's number, with no sign: Kotlin would read one, and XML has none. */
private fun digits(number: String): String? = number.takeIf { it.firstOrNull()?.isLetterOrDigit() == true }

/** Whether XML lets a document hold this character, by its production for `Char`. */
private fun isXmlCharacter(value: Int): Boolean =
    value == 0x9 ||
        value == 0xA ||
        value == 0xD ||
        value in 0x20..0xD7FF ||
        value in 0xE000..0xFFFD ||
        value in 0x10000..0x10FFFF

private fun codePoint(value: Int?, name: String): String {
    if (value == null || !isXmlCharacter(value)) corrupt("&$name; is not a character")
    if (value < 0x10000) return value.toChar().toString()
    val offset = value - 0x10000
    return charArrayOf(
            (0xD800 + (offset shr 10)).toChar(),
            (0xDC00 + (offset and 0x3FF)).toChar(),
        )
        .concatToString()
}
