package com.fenakhay.kwikibot.client.model.dump

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Fixtures trimmed from what `dumps.wikimedia.org` served on 9 November 2026. */
class CatalogTest {

    @Test
    fun `a listing gives its dates newest first and leaves out anything else`() {
        val exports =
            """
            <a href="../">../</a>
            <a href="2026-09-01/">2026-09-01/</a>   01-Sep-2026 09:10   -
            <a href="2026-11-01/">2026-11-01/</a>   08-Nov-2026 09:22   -
            <a href="2026-13-01/">2026-13-01/</a>   08-Nov-2026 09:22   -
            <a href="latest/">latest/</a>          08-Nov-2026 09:22   -
            <a href="2026-10-01/">2026-10-01/</a>   01-Oct-2026 10:12   -
            """
        val legacy =
            """<a href="20261001/">20261001/</a> <a href="20261101/">20261101/</a> <a href="latest/">"""

        Catalog.dates(exports, DumpSet.Export.CURRENT) shouldBe
            listOf(LocalDate(2026, 11, 1), LocalDate(2026, 10, 1), LocalDate(2026, 9, 1))
        Catalog.dates(legacy, DumpSet.Legacy.ARTICLES) shouldBe
            listOf(LocalDate(2026, 11, 1), LocalDate(2026, 10, 1))
        Catalog.dates(exports, DumpSet.Legacy.ARTICLES).shouldBeEmpty()
    }

    @Test
    fun `a SHA256SUMS file gives each file and its sum with the sizes the listing shows`() {
        val sums =
            "B772B0695B84EABB0887D0B116AB3CFD8BD2080704FF80055B81F34E90E6ADDC  enwiktionary-2026-11-01-p6p12889643.xml.bz2\r\n"
        val listing =
            """
            <a href="../">../</a>
            <a href="SHA256SUMS">SHA256SUMS</a>                                         08-Nov-2026 09:22                 110
            <a href="enwiktionary-2026-11-01-p6p12889643.xml.bz2">enwiktionary-2026-11-01-p6p12889643.xml.bz2</a>        08-Nov-2026 09:22          2023233975
            """

        Catalog.checksums(sums, Catalog.sizes(listing)) shouldBe
            listOf(
                DumpFile(
                    "enwiktionary-2026-11-01-p6p12889643.xml.bz2",
                    2_023_233_975L,
                    sha256 = "b772b0695b84eabb0887d0b116ab3cfd8bd2080704ff80055b81f34e90e6addc",
                )
            )
    }

    @Test
    fun `a SHA256SUMS line that is not a sum and a plain name is refused`() {
        val sum = "a".repeat(64)
        for (line in
            listOf(
                "$sum  ../etc/passwd",
                "$sum  dir/file.xml.bz2",
                "$sum  .hidden",
                "$sum  a..b.xml.bz2",
                "${"a".repeat(63)}  short.xml.bz2",
                "$sum  name with space",
                "$sum  x.xml.bz2\n$sum  x.xml.bz2",
            )) {
            assertFailsWith<IllegalArgumentException> { Catalog.checksums(line) }
        }
        Catalog.checksums("$sum *binary-mode.xml.bz2").single().name shouldBe "binary-mode.xml.bz2"
    }

    @Test
    fun `files come in the order of their pages and a split page in the order of its revisions`() {
        val names =
            listOf(
                "w-2026-11-01-p1001p2000.xml.bz2",
                "w-2026-11-01-p1000r6r9.xml.bz2",
                "w-2026-11-01-p11p20.xml.bz2",
                "w-2026-11-01-p1000r1r5.xml.bz2",
                "w-2026-11-01-p9p10.xml.bz2",
            )
        val files = Catalog.ordered(names.map { DumpFile(it, null) })

        files.map { it.name } shouldBe
            listOf(
                "w-2026-11-01-p9p10.xml.bz2",
                "w-2026-11-01-p11p20.xml.bz2",
                "w-2026-11-01-p1000r1r5.xml.bz2",
                "w-2026-11-01-p1000r6r9.xml.bz2",
                "w-2026-11-01-p1001p2000.xml.bz2",
            )
    }

    @Test
    fun `a legacy dump on a large wiki is read from its recombined files and the index comes last`() {
        val files = Catalog.legacyFiles(status(large()), DumpSet.Legacy.MULTISTREAM).orEmpty()

        files.map { it.name } shouldBe
            listOf(
                "enwiktionary-20261101-pages-articles-multistream.xml.bz2",
                "enwiktionary-20261101-pages-articles-multistream-index.txt.bz2",
            )
        files.first().size shouldBe 1_997_622_731L
        files.first().sha1 shouldBe "290b4af2" + "0".repeat(32)
        files.last().isIndex shouldBe true
    }

    @Test
    fun `a legacy dump on a small wiki has no recombining job and its plain job holds the file`() {
        val files = Catalog.legacyFiles(status(SMALL), DumpSet.Legacy.ARTICLES).orEmpty()

        files.single().name shouldBe "iuwiktionary-20261101-pages-articles.xml.bz2"
        files.single().size shouldBe 136_119L
    }

    @Test
    fun `a legacy dump whose job is not done is not ready even when its parts are`() {
        Catalog.legacyFiles(status(large(recombined = "in-progress")), DumpSet.Legacy.MULTISTREAM)
            .shouldBeNull()
        Catalog.legacyFiles(status("""{"jobs": {}}"""), DumpSet.Legacy.ARTICLES).shouldBeNull()
    }

    @Test
    fun `a legacy file with an odd name or no SHA-1 is refused and the URL it gives is ignored`() {
        val crafted =
            """{"jobs": {"articlesdump": {"status": "done", "files": {
                "../escape.xml.bz2": {"size": 1, "sha1": "${"a".repeat(40)}", "url": "https://elsewhere.example/x"}}}}}"""
        val unsigned =
            """{"jobs": {"articlesdump": {"status": "done", "files": {"w-pages-articles.xml.bz2": {"size": 1}}}}}"""

        assertFailsWith<IllegalArgumentException> {
            Catalog.legacyFiles(status(crafted), DumpSet.Legacy.ARTICLES)
        }
        assertFailsWith<IllegalArgumentException> {
                Catalog.legacyFiles(status(unsigned), DumpSet.Legacy.ARTICLES)
            }
            .message
            .orEmpty() shouldContain "SHA-1"
    }

    @Test
    fun `a status file that names no jobs or no files or files that are not objects is no release`() {
        fun job(files: String) = status("""{"jobs": {"articlesdump": {"status": "done"$files}}}""")

        Catalog.legacyFiles(status("""{"version": "0.8"}"""), DumpSet.Legacy.ARTICLES).shouldBeNull()
        Catalog.legacyFiles(job(""), DumpSet.Legacy.ARTICLES).shouldBeNull()
        Catalog.legacyFiles(job(""", "files": {}"""), DumpSet.Legacy.ARTICLES).shouldBeNull()
        assertFailsWith<IllegalArgumentException> {
            Catalog.legacyFiles(job(""", "files": {"w.xml": 3}"""), DumpSet.Legacy.ARTICLES)
        }
        assertFailsWith<IllegalArgumentException> {
            Catalog.legacyFiles(job(""", "files": {"w.xml": {"sha1": "not-hex"}}"""), DumpSet.Legacy.ARTICLES)
        }
    }

    @Test
    fun `files whose names give no range come after those that do and by name`() {
        val names = listOf("b.xml", "w-p99999999999999999999p1.xml", "w-p5p9.xml", "a.xml")

        Catalog.ordered(names.map { DumpFile(it, 1) }).map { it.name } shouldBe
            listOf("w-p5p9.xml", "a.xml", "b.xml", "w-p99999999999999999999p1.xml")
    }

    @Test
    fun `a wiki id that is not one path segment is refused`() {
        for (wiki in listOf("../etc", "en wiki", "EnWiki", "", "en/wiki")) {
            assertFailsWith<IllegalArgumentException> { Catalog.requireWiki(wiki) }
        }
        Catalog.requireWiki("zh_min_nanwiki") shouldBe "zh_min_nanwiki"
    }

    @Test
    fun `a release lives where the server keeps it and the same under a cache`() {
        val date = LocalDate(2026, 11, 1)

        directoryOf("enwiktionary", DumpSet.Export.HISTORY, date) shouldBe
            "other/mediawiki_content_history/enwiktionary/2026-11-01/xml/bzip2"
        directoryOf("enwiktionary", DumpSet.Legacy.ARTICLES, date) shouldBe "enwiktionary/20261101"
        DumpSet.of("Multistream") shouldBe DumpSet.Legacy.MULTISTREAM
        DumpSet.of("pages") shouldBe null
        DumpSet.entries.map { it.id } shouldBe listOf("current", "history", "articles", "multistream")
    }

    private fun status(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private companion object {
        fun large(recombined: String = "done"): String =
            """
            {"version": "0.8", "jobs": {
              "articlesmultistreamdump": {"status": "done", "files": {
                "enwiktionary-20261101-pages-articles-multistream1.xml-p1p1500000.bz2":
                  {"size": 372111625, "url": "/x", "md5": "m", "sha1": "7f86e5ced43b9595e5e04b9238554f3a26bbb753"}}},
              "articlesmultistreamdumprecombine": {"status": "$recombined", "files": {
                "enwiktionary-20261101-pages-articles-multistream-index.txt.bz2":
                  {"size": 82707009, "sha1": "bea9f478${"0".repeat(32)}"},
                "enwiktionary-20261101-pages-articles-multistream.xml.bz2":
                  {"size": 1997622731, "sha1": "290b4af2${"0".repeat(32)}"}}}
            }}
            """

        val SMALL =
            """
            {"version": "0.8", "jobs": {
              "articlesdump": {"status": "done", "files": {
                "iuwiktionary-20261101-pages-articles.xml.bz2":
                  {"size": 136119, "sha1": "${"c".repeat(40)}", "url": "/iuwiktionary/20261101/iuwiktionary-20261101-pages-articles.xml.bz2"}}}
            }}
            """
    }
}
