package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.node.ExternalLink
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ExternalLinkParsingTest {

    private fun links(text: String): List<ExternalLink> =
        Wikitext.parse(text)
            .also { it.serialize() shouldBe text }
            .allNodes()
            .filterIsInstance<ExternalLink>()
            .toList()

    private fun urls(text: String): List<String> = links(text).map { it.url.serialize() }

    @Test
    fun `a bracketed link may name its host by an IPv6 address in brackets`() {
        urls("[http://[::1]:80/ x]") shouldBe listOf("http://[::1]:80/")
        urls("[http://[::ffff:1.2.3.4]/ x]") shouldBe listOf("http://[::ffff:1.2.3.4]/")
        urls("[http://[2001:DB8::a] x]") shouldBe listOf("http://[2001:DB8::a]")
    }

    @Test
    fun `brackets after the scheme that hold no address or never close make no link`() {
        for (text in
            listOf("[http://[] x]", "[http://[::1 x]", "[http://[::1", "[http://[g] x]", "[http://[::1]")) {
            links(text).shouldBeEmpty()
        }
    }

    @Test
    fun `a URL ends at a delete character and at a replacement character`() {
        urls("http://x.org/a\u007Fb") shouldBe listOf("http://x.org/a")
        urls("http://x.org/a�b") shouldBe listOf("http://x.org/a")
        urls("http://x.org/a\u0001b") shouldBe listOf("http://x.org/a")
        urls("http://x.org/a　b") shouldBe listOf("http://x.org/a")
    }

    @Test
    fun `the text of a bracketed link may hold a tab and no other control or replacement character`() {
        links("[http://x.org a\tb]").single().title?.serialize() shouldBe "a\tb"
        links("[http://x.org a\u0001b]").single().brackets shouldBe false
        links("[http://x.org a�b]").single().brackets shouldBe false
        links("[http://x.org a\nb]").single().brackets shouldBe false
    }

    @Test
    fun `a bare URL keeps the semicolon of a character reference it ends with`() {
        urls("see http://x.org/&amp; ok") shouldBe listOf("http://x.org/&amp;")
        urls("see http://x.org/&#123; ok") shouldBe listOf("http://x.org/&#123;")
        urls("see http://x.org/&#x7B; ok") shouldBe listOf("http://x.org/&#x7B;")
        urls("see http://x.org/&#X7b; ok") shouldBe listOf("http://x.org/&#X7b;")
    }

    @Test
    fun `a bare URL leaves out a semicolon that ends no character reference`() {
        urls("see http://x.org/abc; ok") shouldBe listOf("http://x.org/abc")
        urls("see http://x.org/a123; ok") shouldBe listOf("http://x.org/a123")
        urls("see http://x.org/7B; ok") shouldBe listOf("http://x.org/7B")
        urls("see http://x.org/x7B; ok") shouldBe listOf("http://x.org/x7B")
        urls("see http://x.org/#; ok") shouldBe listOf("http://x.org/#")
        urls("see http://x.org/&; ok") shouldBe listOf("http://x.org/&")
    }

    @Test
    fun `an address with no scheme of its own links only in brackets`() {
        links("//e.org a").shouldBeEmpty()
        urls("[//e.org a]") shouldBe listOf("//e.org")
    }

    @Test
    fun `a line of bracketed links that never close is text and a later line still links`() {
        urls("[http://a [http://b [http://c\n[http://d e]") shouldBe
            listOf("http://a", "http://b", "http://c", "http://d")
        links("[http://a [http://b [http://c\n[http://d e]").map { it.brackets } shouldBe
            listOf(false, false, false, true)
    }

    @Test
    fun `a bracketed link may open inside the address of an earlier one that never closed`() {
        val feeds = ParseOptions(protocols = ParseOptions.WIKIMEDIA_PROTOCOLS + "feed:")
        val text = "[http://[feed:1]"

        val links = Wikitext.parse(text, feeds).also { it.serialize() shouldBe text }.allNodes()

        links.filterIsInstance<ExternalLink>().map { it.url.serialize() to it.brackets }.toList() shouldBe
            listOf("feed:1" to true)
    }
}
