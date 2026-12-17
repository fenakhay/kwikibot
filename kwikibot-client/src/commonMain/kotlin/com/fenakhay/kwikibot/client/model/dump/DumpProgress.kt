package com.fenakhay.kwikibot.client.model.dump

/**
 * How far a fetch or a check of a release has come.
 *
 * @property file the file that last moved on.
 * @property bytes how many bytes of the release are done, in every file together.
 * @property totalBytes how many bytes the release holds, or `null` when the server did not say for every
 *   file.
 * @property filesDone how many of its files are done.
 * @property files how many files it has.
 */
public data class DumpProgress(
    val file: String,
    val bytes: Long,
    val totalBytes: Long?,
    val filesDone: Int,
    val files: Int,
)
