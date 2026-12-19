package com.fenakhay.kwikibot.wikitext

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ApostropheParsingTest {

    private fun parse(text: String): Markup = Wikitext.parse(text).also { it.serialize() shouldBe text }

    private fun formatting(text: String): List<String> =
        parse(text)
            .tags()
            .filter { it.wikiMarkup != null }
            .map { "${it.wikiMarkup}${it.contents?.serialize()}" }

    @Test
    fun `apostrophes in a link a tag's attributes run into close nothing once the line has no partner`() {
        formatting("''a <b [[x|>''y'']]") shouldBe emptyList()
        formatting("'''a <b [[x|>'''y''']]") shouldBe emptyList()
    }

    @Test
    fun `apostrophes after such a link still partner the ones before it`() {
        formatting("''a <b [[x|>''y]] ''z") shouldBe listOf("''a <b [[x|>''y]] ")
    }

    @Test
    fun `apostrophes in a link's text partner each other and not those around the link`() {
        formatting("''a [[x|''b'']] ''c") shouldBe listOf("''a [[x|''b'']] ", "''b")
    }
}
