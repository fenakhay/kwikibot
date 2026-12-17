package com.fenakhay.kwikibot.client.model.dump

import kotlinx.datetime.LocalDate
import kotlinx.datetime.format

/**
 * One file of a dump release, with what it must hash to.
 *
 * @property name the file's name, as the server lists it.
 * @property size its length in bytes, or `null` when the server did not say.
 * @property sha256 its SHA-256 in lowercase hexadecimal, which a content export gives.
 * @property sha1 its SHA-1 in lowercase hexadecimal, which a legacy dump gives.
 */
public data class DumpFile(
    val name: String,
    val size: Long?,
    val sha256: String? = null,
    val sha1: String? = null,
) {
    /** Whether this is a multistream dump's index rather than pages. */
    internal val isIndex: Boolean
        get() = INDEX in name
}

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
        get() = if (files.all { it.size != null }) files.sumOf { it.size ?: 0L } else null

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

/** What a multistream index's file name holds. */
private const val INDEX = "multistream-index"
