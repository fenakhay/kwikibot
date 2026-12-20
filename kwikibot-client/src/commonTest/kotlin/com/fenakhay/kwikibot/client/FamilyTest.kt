package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.client.model.MatrixWiki
import com.fenakhay.kwikibot.model.LangCode
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Where a family puts the wiki for a language code, and the codes that cannot start a host. */
class FamilyTest {

    @Test
    fun `a language code is the first label of the family's domain`() {
        Family.WIKIPEDIA.endpoint(LangCode("zh-min-nan")).server shouldBe "zh-min-nan.wikipedia.org"
        Family.WIKTIONARY.endpoint(LangCode("en")).server shouldBe "en.wiktionary.org"
    }

    @Test
    fun `a code that would move the wiki off the family's domain is refused`() {
        listOf(
                "evil.example/",
                "evil.example?",
                "evil.example#",
                "a@evil.example",
                "evil.example",
                "-en",
                "en-",
                "",
            )
            .forEach { code ->
                assertFailsWith<IllegalArgumentException> { Family.WIKIPEDIA.endpoint(LangCode(code)) }
            }
    }

    @Test
    fun `a known project is found by its name whatever its case and an unknown one is not`() {
        Family.named("Wiktionary") shouldBe Family.WIKTIONARY
        Family.named("commons") shouldBe Family.COMMONS
        Family.named("wikia").shouldBeNull()
    }

    @Test
    fun `a wiki of one's own is one site wherever its language code says`() {
        val family = Family.custom("lab", "wiki.example.org", scriptPath = "")

        family.name shouldBe "lab"
        family.endpoint(LangCode("fr")) shouldBe ApiEndpoint("wiki.example.org", scriptPath = "")
        Family.custom("lab", "wiki.example.org").endpoint(LangCode("fr")).scriptPath shouldBe "/w"
    }

    @Test
    fun `an endpoint is a family of its own named after its host unless told otherwise`() {
        val endpoint = ApiEndpoint("wiki.example.org", scriptPath = "/mw")

        Family.at(endpoint).name shouldBe "wiki.example.org"
        Family.at(endpoint, "lab").name shouldBe "lab"
        Family.at(endpoint).endpoint(LangCode("en")) shouldBe endpoint
    }

    @Test
    fun `a matrix wiki outside any project is a family named after its database`() {
        val wiki = MatrixWiki(WikiId("commonswiki"), url = "https://commons.wikimedia.org")

        Family.of(wiki).name shouldBe "commonswiki"
        Family.of(wiki.copy(project = "commons")).name shouldBe "commons"
    }
}
