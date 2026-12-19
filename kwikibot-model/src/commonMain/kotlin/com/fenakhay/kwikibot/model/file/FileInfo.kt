package com.fenakhay.kwikibot.model.file

import kotlin.time.Instant

/**
 * One version of a file, as `prop=imageinfo` reports it.
 *
 * A file page has a history like any other page, and each entry here is one upload rather than one edit of
 * the description. The newest is first, which is the order the API returns.
 */
public data class FileInfo(
    /** Where the file itself can be fetched. */
    val url: String,
    /** The wiki page describing it. */
    val descriptionUrl: String? = null,
    /** The file size in bytes. */
    val size: Long = 0,
    /** Width in pixels, zero for a file with no dimensions such as audio. */
    val width: Int = 0,
    /** Height in pixels, zero for a file with no dimensions. */
    val height: Int = 0,
    /** The MIME type, `image/jpeg` and the like. */
    val mimeType: String? = null,
    /** `BITMAP`, `DRAWING`, `AUDIO`, `VIDEO`, `OFFICE`, as MediaWiki classifies it. */
    val mediaType: String? = null,
    /** The content hash, which is how a duplicate is recognised. */
    val sha1: String? = null,
    /** When this version was uploaded. */
    val timestamp: Instant? = null,
    /** Who uploaded it. */
    val user: String? = null,
    /** The upload summary. */
    val comment: String? = null,
) {
    /** Whether this version has pixel dimensions, which audio and documents do not. */
    val hasDimensions: Boolean
        get() = width > 0 && height > 0
}
