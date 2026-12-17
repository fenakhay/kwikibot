package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.protocol.decode.long
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.string
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject

/**
 * Reading what Wikimedia's dump server says about its releases: the dates in a directory listing, the files
 * and checksums of a content export's `SHA256SUMS`, and the jobs of a legacy dump's `dumpstatus.json`.
 *
 * Every wiki id and file name read here becomes part of a path on disk, so each is checked to be one segment
 * of plain characters before anything else uses it.
 */
internal object Catalog {

    private val ISO_HREF = Regex("""href="(\d{4}-\d{2}-\d{2})/"""")

    private val COMPACT_HREF = Regex("""href="(\d{8})/"""")

    private val CHECKSUM_LINE = Regex("""^([0-9a-fA-F]{64}) [ *](\S+)$""")

    private val SHA1 = Regex("""^[0-9a-fA-F]{40}$""")

    private val LISTED_SIZE = Regex("""href="([^"/]+)"[^>]*>[^<]*</a>\s+\S+\s+\S+\s+(\d+)\s*$""")

    private val WIKI = Regex("""^[a-z0-9_]+$""")

    private val NAME = Regex("""^[A-Za-z0-9._-]+$""")

    private val RANGE = Regex("""p(\d+)(?:p\d+|r(\d+)r\d+)""")

    /**
     * The dates a listing of [set]'s releases names, newest first, leaving out anything that is not a date.
     */
    fun dates(listing: String, set: DumpSet): List<LocalDate> {
        val [pattern, format] =
            when (set) {
                is DumpSet.Export -> ISO_HREF to LocalDate.Formats.ISO
                is DumpSet.Legacy -> COMPACT_HREF to COMPACT
            }
        return pattern
            .findAll(listing)
            .mapNotNull { runCatching { format.parse(it.groupValues[1]) }.getOrNull() }
            .distinct()
            .sortedDescending()
            .toList()
    }

    /**
     * The files and SHA-256 sums a `SHA256SUMS` file lists, in the order their pages come in, with the sizes
     * [sizes] knows of.
     *
     * @throws IllegalArgumentException for a line that is not a sum and a plain file name, or a name listed
     *   twice, since a release that names a file oddly is not one to write to disk.
     */
    fun checksums(text: String, sizes: Map<String, Long> = emptyMap()): List<DumpFile> {
        val files =
            text
                .lineSequence()
                .map { it.trimEnd('\r') }
                .filter { it.isNotBlank() }
                .map { line ->
                    val match =
                        requireNotNull(CHECKSUM_LINE.matchEntire(line)) { "not a SHA-256 sum: '$line'" }
                    val name = requireName(match.groupValues[2])
                    DumpFile(name, sizes[name], sha256 = match.groupValues[1].lowercase())
                }
                .toList()
        requireDistinct(files)
        return ordered(files)
    }

    /**
     * The size of each file a server's directory listing shows in bytes, leaving out any it shows otherwise.
     */
    fun sizes(listing: String): Map<String, Long> =
        listing
            .lineSequence()
            .mapNotNull { LISTED_SIZE.find(it) }
            .associate { it.groupValues[1] to it.groupValues[2].toLong() }

    /**
     * The files of [set] a legacy dump's `dumpstatus.json` lists, in the order their pages come in, or `null`
     * while the dump is not finished.
     *
     * A large wiki's dump is in parts, recombined into one file by a job of its own, which has to be done. A
     * small wiki has no such job, and its plain job already holds the one file. The URL each file gives is
     * left out: a file's address is made from the release and its name, so a status file cannot send a
     * download elsewhere.
     *
     * @throws IllegalArgumentException for a file with an odd name or no SHA-1.
     */
    fun legacyFiles(status: JsonObject, set: DumpSet.Legacy): List<DumpFile>? {
        val jobs = status.obj("jobs") ?: return null
        val job = jobs.obj(set.job) ?: jobs.obj(set.parts) ?: return null
        val listed = job.obj("files")
        if (job.string("status") != DONE || listed.isNullOrEmpty()) return null
        val files = listed.map { [name, value] ->
            val file = value as? JsonObject ?: JsonObject(emptyMap())
            val sha1 = file.string("sha1")
            require(sha1 != null && SHA1.matches(sha1)) { "$name has no SHA-1" }
            DumpFile(requireName(name), file.long("size"), sha1 = sha1.lowercase())
        }
        requireDistinct(files)
        return ordered(files)
    }

    /** [wiki], once it is known to be a database name, which is one segment of a path. */
    fun requireWiki(wiki: String): String {
        require(WIKI.matches(wiki)) { "'$wiki' is not a wiki's database name, such as enwiktionary" }
        return wiki
    }

    /** [name], once it is known to be a plain file name, which cannot reach outside its directory. */
    fun requireName(name: String): String {
        require(NAME.matches(name) && !name.startsWith('.') && ".." !in name) {
            "'$name' is not a plain file name"
        }
        return name
    }

    private fun requireDistinct(files: List<DumpFile>) {
        val twice = files.groupBy { it.name }.filterValues { it.size > 1 }.keys
        require(twice.isEmpty()) { "${twice.joinToString()} listed more than once" }
    }

    /**
     * [files] in the order their pages come in: by the page range their names give, numerically, a page split
     * by revision ranges in the order of its revisions, then any file whose name gives no range, then the
     * indexes.
     */
    fun ordered(files: List<DumpFile>): List<DumpFile> =
        files.sortedWith(
            compareBy<DumpFile> { it.isIndex }
                .thenBy { rangeOf(it.name) == null }
                .thenBy { rangeOf(it.name)?.first ?: 0L }
                .thenBy { rangeOf(it.name)?.second ?: 0L }
                .thenBy { it.name }
        )

    /**
     * The first page and the first revision a file's name says it holds, the revision 0 when it gives none.
     */
    private fun rangeOf(name: String): Pair<Long, Long>? {
        val match = RANGE.findAll(name).lastOrNull() ?: return null
        val page = match.groupValues[1].toLongOrNull() ?: return null
        return page to (match.groupValues[2].toLongOrNull() ?: 0L)
    }

    private const val DONE = "done"
}
