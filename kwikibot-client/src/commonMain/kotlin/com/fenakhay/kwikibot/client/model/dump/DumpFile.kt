package com.fenakhay.kwikibot.client.model.dump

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

/** What a multistream index's file name holds. */
private const val INDEX = "multistream-index"
