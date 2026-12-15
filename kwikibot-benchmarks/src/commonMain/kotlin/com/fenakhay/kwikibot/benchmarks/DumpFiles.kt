@file:Suppress("MagicNumber")

package com.fenakhay.kwikibot.benchmarks

import kotlin.random.Random
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/**
 * The dumps the dump benchmarks read, made from the corpus's pages: the corpus [COPIES] times over, about
 * nine thousand pages, written once beside the corpus.
 */
internal object DumpFiles {
    /** How many times the corpus is repeated. */
    const val COPIES = 40

    /** How many revisions each page of the history dump has. */
    const val REVISIONS = 5

    /** The dump with only what a page needs, a title, a namespace, ids and text. */
    const val PLAIN = "dump-benchmark.xml"

    /** The dump with each page given [REVISIONS] revisions. */
    const val HISTORY = "dump-benchmark-history.xml"

    /** The dump with every field a real one has. */
    const val FULL = "dump-benchmark-full.xml"

    /** The plain dump compressed as gzip. */
    const val GZIP = "$PLAIN.gz"

    /** The plain dump compressed as bzip2. */
    const val BZIP2 = "$PLAIN.bz2"

    /** How often, in pages, the full dump gives a page numeric references, and another deleted text. */
    private const val RARE = 100

    /** How many people the full dump's revisions are shared between. */
    private const val EDITORS = 997

    /**
     * The dump at [name] beside the corpus, with each page given [revisions] revisions, written once. Each
     * writer writes a file of its own and moves it into place whole, so two at once cannot mix their bytes.
     */
    fun written(name: String, revisions: Int): Path =
        writtenOnce(name) { out ->
            var id = 0
            repeat(COPIES) {
                for (text in Corpus.pages) {
                    id++
                    out.writeString("<page><title>Page $id</title><ns>0</ns><id>$id</id>\n")
                    repeat(revisions) { revision ->
                        out.writeString("<revision><id>${id * revisions + revision}</id><text>")
                        out.writeString(escaped(text, quotes = false))
                        out.writeString("</text></revision>\n")
                    }
                    out.writeString("</page>\n")
                }
            }
        }

    /**
     * The dump at [name] beside the corpus, [FULL] unless another is given, written once, with every field
     * MediaWiki writes for a revision: a timestamp, a contributor named by account or by address, a comment,
     * the minor flag on some, the model, the format, the parent and the hash. Quotes in text are escaped as
     * MediaWiki escapes them, and one page in [RARE] has numeric references in its text, and another deleted
     * text and comment.
     */
    fun full(name: String = FULL): Path =
        writtenOnce(name) { out ->
            var id = 0
            repeat(COPIES) {
                for (text in Corpus.pages) {
                    id++
                    out.writeString(
                        "  <page>\n    <title>Page $id</title>\n    <ns>0</ns>\n    <id>$id</id>\n"
                    )
                    out.writeString("    <revision>\n      <id>${id * 2 + 1}</id>\n")
                    out.writeString("      <parentid>${id * 2}</parentid>\n")
                    out.writeString("      <timestamp>${timestamp(id)}</timestamp>\n")
                    out.writeString("      <contributor>\n")
                    if (id % 5 == 0) {
                        out.writeString("        <ip>192.0.2.${id % 256}</ip>\n")
                    } else {
                        out.writeString("        <username>Editor ${id % EDITORS}</username>\n")
                        out.writeString("        <id>${100_000 + id % EDITORS}</id>\n")
                    }
                    out.writeString("      </contributor>\n")
                    if (id % 3 == 0) out.writeString("      <minor />\n")
                    val deleted = id % RARE == RARE / 2
                    if (deleted) out.writeString("      <comment deleted=\"deleted\" />\n")
                    else out.writeString("      <comment>/* Edit */ tidied &quot;page $id&quot;</comment>\n")
                    out.writeString("      <model>wikitext</model>\n      <format>text/x-wiki</format>\n")
                    if (deleted) {
                        out.writeString("      <text bytes=\"${text.length}\" deleted=\"deleted\" />\n")
                    } else {
                        out.writeString("      <text bytes=\"${text.length}\" xml:space=\"preserve\">")
                        val body = escaped(text, quotes = true)
                        out.writeString(if (id % RARE == 0) "&#8211;$body&#x2014;" else body)
                        out.writeString("</text>\n")
                    }
                    out.writeString("      <sha1>${sha1(id)}</sha1>\n    </revision>\n  </page>\n")
                }
            }
        }

    private fun writtenOnce(name: String, pages: (Sink) -> Unit): Path {
        val path = Path(CORPUS_DIRECTORY, name)
        if (SystemFileSystem.exists(path)) return path
        val partial = Path(CORPUS_DIRECTORY, "$name.${Random.nextLong().toULong()}.partial")
        SystemFileSystem.sink(partial).buffered().use { out ->
            out.writeString(
                "<mediawiki version=\"0.11\">\n<siteinfo><sitename>Benchmark</sitename></siteinfo>\n"
            )
            pages(out)
            out.writeString("</mediawiki>\n")
        }
        SystemFileSystem.atomicMove(partial, path)
        return path
    }

    /** A timestamp in MediaWiki's form, different for each page. */
    private fun timestamp(id: Int): String {
        fun two(value: Int) = value.toString().padStart(2, '0')
        return "20${two(10 + id % 16)}-${two(1 + id % 12)}-${two(1 + id % 28)}T" +
            "${two(id % 24)}:${two(id % 60)}:${two(id * 7 % 60)}Z"
    }

    /** Thirty-one base-36 digits, as a dump's hashes are written. */
    private fun sha1(id: Int): String = (id.toLong() * 2_654_435_761L).toString(36).padStart(31, 'k')

    private fun escaped(text: String, quotes: Boolean): String {
        val escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return if (quotes) escaped.replace("\"", "&quot;") else escaped
    }
}

/**
 * The plain dump compressed as [name] says, [DumpFiles.GZIP] or [DumpFiles.BZIP2]. The JVM writes it, having
 * the compressors; elsewhere the build has the JVM write it before the benchmarks run.
 */
internal expect fun compressedDump(name: String): Path
