package com.fenakhay.kwikibot.client.model.dump

import kotlinx.datetime.LocalDate
import kotlinx.datetime.format

/**
 * A dump of one wiki, of one [set], made on one [date], with the files it is made of, in the order their
 * pages come in.
 *
 * @property wiki the wiki's database name, `enwiktionary`.
 * @property set which dump it is.
 * @property date the day it is as of, the 1st of a month.
 * @property files every file of the release, a multistream dump's index included.
 */
public data class DumpRelease(
    val wiki: String,
    val set: DumpSet,
    val date: LocalDate,
    val files: List<DumpFile>,
) {
    /** The length of every file together, or `null` when the server did not give one of them. */
    val size: Long?
        get() = totalSize(files)

    /** Where the release lives under a server's or a cache's root, the same on both. */
    internal val directory: String
        get() = directoryOf(wiki, set, date)
}

/** Where a release of [wiki] and [set] made on [date] lives under a server's or a cache's root. */
internal fun directoryOf(wiki: String, set: DumpSet, date: LocalDate): String =
    when (set) {
        is DumpSet.Export -> "other/${set.dataset}/$wiki/${date.format(LocalDate.Formats.ISO)}/xml/bzip2"
        is DumpSet.Legacy -> "$wiki/${date.format(COMPACT)}"
    }

/** A legacy dump's date as its directory names it, `20261101`. */
internal val COMPACT = LocalDate.Format {
    year()
    monthNumber()
    day()
}

/** The length of [files] together, or `null` when one of them has none. */
internal fun totalSize(files: List<DumpFile>): Long? {
    var total = 0L
    for (file in files) total += file.size ?: return null
    return total
}
