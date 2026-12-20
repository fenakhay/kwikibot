package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.model.DumpPage
import com.fenakhay.kwikibot.client.model.DumpRevisions
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlinx.coroutines.channels.Channel

/** About how many bytes of pages a batch holds before it is handed to a worker. */
internal const val BATCH_BYTES = 1 shl 18

/** How large the arrays a splitter keeps its bytes in are, when pooled: a piece read and a page's tail. */
private const val SPLIT_ARRAY = PIECE + (PIECE shr 2)

/**
 * The arrays a [PageSplitter] keeps its bytes in while its pages are parsed on other threads. Pages are
 * handed on as ranges of these arrays rather than copied out, so an array goes back to the pool only once the
 * splitter has moved on from it and every batch with a range of it has been parsed. At most [kept] are
 * pooled; any beyond, and any larger one taken for a longer page, are left to the collector.
 */
internal class SplitArrays(kept: Int) : Carries {
    private val free = Channel<ByteArray>(kept)
    private var current: SharedArray? = null

    override fun replace(old: ByteArray, size: Int): ByteArray {
        letGo()
        return if (size <= SPLIT_ARRAY) free.tryReceive().getOrNull() ?: ByteArray(SPLIT_ARRAY)
        else ByteArray(size)
    }

    /**
     * The hold on [bytes], the splitter's array, made when a batch first takes a range of it. The splitter
     * moves on from an array a batch has a range of only through [replace], which lets go of the hold, so a
     * hold already made is on [bytes].
     */
    fun shared(bytes: ByteArray): SharedArray = current ?: SharedArray(bytes, this).also { current = it }

    /** Lets go of the splitter's own hold on its array, at the end. */
    fun finish() {
        if (current != null) letGo()
    }

    /** Lets go of the hold on the splitter's array, which a batch took a range of before it moved on. */
    private fun letGo() {
        val held = current!!
        current = null
        held.release()
    }

    /** Takes back an array no range of which is read any more. */
    fun giveBack(bytes: ByteArray) {
        if (bytes.size == SPLIT_ARRAY) {
            val _ = free.trySend(bytes)
        }
    }
}

/**
 * An array of a [SplitArrays] and how many still read it: the splitter until it moves on, and each batch with
 * a range of it until that batch is parsed.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class SharedArray(val bytes: ByteArray, private val owner: SplitArrays) {
    private val holders = AtomicInt(1)

    /** Holds the array for one more reader. */
    fun hold() {
        val _ = holders.incrementAndFetch()
    }

    /** Lets go of one reader's hold, giving the array back once nobody holds it. */
    fun release() {
        if (holders.decrementAndFetch() == 0) owner.giveBack(bytes)
    }
}

/**
 * Pages handed to a worker together, so that coordinating workers costs once a batch and not once a page:
 * each a range of an array, all of them of the one [shared] array or of arrays of their own.
 */
internal class PageBatch {
    private var arrays = arrayOfNulls<ByteArray>(INITIAL)
    private var starts = IntArray(INITIAL)
    private var ends = IntArray(INITIAL)

    /** How many pages it holds. */
    var size: Int = 0
        private set

    /** How many bytes its pages take. */
    var bytes: Int = 0
        private set

    /** The splitter's array its ranges are of, held until it is parsed, or `null` if none is. */
    var shared: SharedArray? = null
        private set

    /** Adds the page from [from] to [to] of [array], an array of its own unless [of] holds it. */
    fun add(array: ByteArray, from: Int, to: Int, of: SharedArray?) {
        if (of != null && shared == null) {
            of.hold()
            shared = of
        }
        if (size == arrays.size) {
            arrays = arrays.copyOf(size * 2)
            starts = starts.copyOf(size * 2)
            ends = ends.copyOf(size * 2)
        }
        arrays[size] = array
        starts[size] = from
        ends[size] = to
        size += 1
        bytes += to - from
    }

    /** The page at [index], parsed as [parsePage] parses it. */
    fun parse(index: Int, namespaces: Set<Int>): DumpPage? =
        parsePage(arrays[index]!!, starts[index], ends[index], namespaces)

    /** Says it has been parsed, letting go of its array. */
    fun done() {
        shared?.release()
        shared = null
    }

    private companion object {
        const val INITIAL = 64
    }
}

/**
 * Cuts the XML [splitting] gives into pages and hands them to [send] in batches of about [BATCH_BYTES], each
 * page a range of the array the splitter read it into, which is not written over until the batch is parsed.
 *
 * A damaged dump sends every page before the damage, then throws. [pooled] says how many of the splitter's
 * arrays to keep for use again.
 */
internal suspend fun batchesOf(
    splitting: Splitting,
    revisions: DumpRevisions,
    namespaces: Set<Int>,
    pooled: Int,
    send: suspend (PageBatch) -> Unit,
) {
    val arrays = SplitArrays(pooled)
    val splitter = PageSplitter(revisions = revisions, namespaces = namespaces, carries = arrays)
    var batch = PageBatch()
    suspend fun handOn() {
        if (batch.size == 0) return
        val full = batch
        batch = PageBatch()
        send(full)
    }
    try {
        splitting(splitter) { array, from, to ->
            val of = if (splitter.keeps(array)) arrays.shared(array) else null
            if (of != null && batch.shared != null && batch.shared !== of) handOn()
            batch.add(array, from, to, of)
            if (batch.bytes >= BATCH_BYTES) handOn()
        }
        splitter.finish()
    } catch (e: DumpFormatException) {
        handOn()
        throw e
    } finally {
        arrays.finish()
    }
    handOn()
}

/** What parsing a batch gave: its pages, then the failure that stopped it, if one did. */
internal class ParsedBatch(val pages: List<DumpPage>, val failure: DumpFormatException?)

/** The pages of [batch] in its order, up to the first that cannot be parsed. */
internal fun parsedBatch(batch: PageBatch, namespaces: Set<Int>): ParsedBatch {
    val pages = ArrayList<DumpPage>(batch.size)
    try {
        for (index in 0 until batch.size) batch.parse(index, namespaces)?.let(pages::add)
    } catch (e: DumpFormatException) {
        return ParsedBatch(pages, e)
    } finally {
        batch.done()
    }
    return ParsedBatch(pages, null)
}
