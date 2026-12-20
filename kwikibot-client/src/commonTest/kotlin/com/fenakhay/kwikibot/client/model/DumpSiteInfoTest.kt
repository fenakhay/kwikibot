package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.TitleCase
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

/** A dump's `<siteinfo>`, compared, printed and read as a namespace map. */
class DumpSiteInfoTest {

    private val main = DumpNamespace(0, TitleCase.CASE_SENSITIVE, "")
    private val talk = DumpNamespace(1, null, "Talk")

    private val info =
        DumpSiteInfo(
            siteName = "Wiktionary",
            dbName = "enwiktionary",
            base = "https://en.wiktionary.org/wiki/Main_Page",
            generator = "MediaWiki 1.47.0",
            case = TitleCase.CASE_SENSITIVE,
            namespaces = listOf(main, talk),
            schemaVersion = "0.11",
            language = "en",
        )

    private fun copy(
        siteName: String? = info.siteName,
        dbName: String? = info.dbName,
        base: String? = info.base,
        generator: String? = info.generator,
        case: TitleCase? = info.case,
        namespaces: List<DumpNamespace> = info.namespaces,
        schemaVersion: String? = info.schemaVersion,
        language: String? = info.language,
    ) = DumpSiteInfo(siteName, dbName, base, generator, case, namespaces, schemaVersion, language)

    @Test
    fun `two site infos are equal only when every field is`() {
        copy() shouldBe info
        copy().hashCode() shouldBe info.hashCode()

        val others =
            listOf(
                copy(siteName = "Wikipedia"),
                copy(dbName = "frwiktionary"),
                copy(base = null),
                copy(generator = "MediaWiki 1.46.0"),
                copy(case = TitleCase.FIRST_LETTER),
                copy(namespaces = listOf(main)),
                copy(schemaVersion = "0.10"),
                copy(language = "fr"),
            )
        for (other in others) other shouldNotBe info
        info.equals("enwiktionary") shouldBe false
    }

    @Test
    fun `a site info prints every field`() {
        info.toString() shouldBe
            "DumpSiteInfo(siteName=Wiktionary, dbName=enwiktionary, " +
                "base=https://en.wiktionary.org/wiki/Main_Page, generator=MediaWiki 1.47.0, " +
                "case=CASE_SENSITIVE, namespaces=[DumpNamespace(key=0, case=CASE_SENSITIVE, name=), " +
                "DumpNamespace(key=1, case=null, name=Talk)], schemaVersion=0.11, language=en)"
    }

    @Test
    fun `two namespaces are equal only when their number case and name are`() {
        DumpNamespace(1, null, "Talk") shouldBe talk
        DumpNamespace(1, null, "Talk").hashCode() shouldBe talk.hashCode()

        DumpNamespace(2, null, "Talk") shouldNotBe talk
        DumpNamespace(1, TitleCase.FIRST_LETTER, "Talk") shouldNotBe talk
        DumpNamespace(1, null, "Discussion") shouldNotBe talk
        talk.equals("Talk") shouldBe false
    }

    @Test
    fun `a namespace that names no case takes the wiki's and else the first letter rule`() {
        info.namespaceMap[Namespace(1)]?.case shouldBe TitleCase.CASE_SENSITIVE
        copy(case = null).namespaceMap[Namespace(1)]?.case shouldBe TitleCase.FIRST_LETTER
        copy(case = TitleCase.FIRST_LETTER).namespaceMap[Namespace(0)]?.case shouldBe TitleCase.CASE_SENSITIVE
    }
}
