package com.fenakhay.kwikibot.client.model

import com.fenakhay.kwikibot.client.model.dump.DumpFormatException
import com.fenakhay.kwikibot.model.title.TitleCase
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.io.Buffer
import kotlinx.io.write

/** A dump's `<siteinfo>` written without the tags around it, or with its own tags left open. */
class SiteInfoReadingTest {

    private fun siteInfo(xml: String): DumpSiteInfo? =
        XmlDump.siteInfo(Buffer().apply { write(xml.encodeToByteArray()) }, Compression.NONE)

    private fun refused(xml: String): String? = assertFailsWith<DumpFormatException> { siteInfo(xml) }.message

    @Test
    fun `a siteinfo with no dump tag before it has no schema version or language`() {
        val info =
            siteInfo(
                    "<siteinfo><sitename>Test</sitename><namespaces><namespace key=\"0\" />" +
                        "<namespace key=\" 1 \" case=\"case-sensitive\">Talk</namespace></namespaces></siteinfo>"
                )
                .shouldNotBeNull()

        info.schemaVersion.shouldBeNull()
        info.language.shouldBeNull()
        info.namespaces shouldBe
            listOf(DumpNamespace(0, null, ""), DumpNamespace(1, TitleCase.CASE_SENSITIVE, "Talk"))
    }

    @Test
    fun `a siteinfo or an element of it left open is refused`() {
        refused(
            "<mediawiki><siteinfo><sitename>Test</sitename><page><title>A</title></page></mediawiki>"
        ) shouldBe "the dump ends inside the siteinfo"
        refused("<siteinfo><sitename>Test</siteinfo>") shouldBe "the siteinfo's <sitename> is not closed"
    }

    @Test
    fun `a namespace with no number or left open is refused`() {
        for (namespace in
            listOf("<namespace case=\"first-letter\">Talk</namespace>", "<namespace key=\"x\"/>")) {
            refused("<siteinfo><namespaces>$namespace</namespaces></siteinfo>") shouldBe
                "a namespace in the siteinfo has no number"
        }
        refused("<siteinfo><namespaces><namespace key=\"1\">Talk</siteinfo>") shouldBe
            "a namespace in the siteinfo is not closed"
        refused("<siteinfo><namespaces><namespace key=\"1\"</siteinfo>") shouldBe
            "a namespace in the siteinfo is not closed"
    }
}
