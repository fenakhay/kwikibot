package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.kwikibot.wikitext.node.Template
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Categories named as `{{cat}}`, `{{cln}}` and `{{C}}` name them. */
class CategoriesTest {

    private val english = language("en")
    private val french = language("fr")

    private fun template(text: String): Template = Wikitext.parse(text).nodes.single() as Template

    @Test
    fun `each template names its categories as Module utilities templates does`() {
        cln(french, "nouns", "lemmas").categories shouldBe listOf("French nouns", "French lemmas")
        cln(french, "nouns", "lemmas").toString() shouldBe "{{cln|fr|nouns|lemmas}}"
        topic(french, "Food").categories shouldBe listOf("fr:Food")
        topic(french, "Food").toString() shouldBe "{{C|fr|Food}}"
        categorize(french, "Munster Irish").categories shouldBe listOf("Munster Irish")
        categorize(french, "Munster Irish").toString() shouldBe "{{cat|fr|Munster Irish}}"
    }

    @Test
    fun `an etymology-only language is named by its full language`() {
        val early = language("en-ear")
        topic(early, "Food").categories shouldBe listOf("en:Food")
        cln(early, "nouns").categories shouldBe listOf("English nouns")
    }

    @Test
    fun `a template on a page is read with everything it says`() {
        val read = Categorization.of(template("{{c|en,fr|Food||Drinks|sort=x|sort3=y}}"), TEST_CATALOG)!!
        read.format shouldBe CategoryFormat.TOPIC
        read.languages shouldBe listOf(english, french)
        read.names shouldBe listOf("Food", "Drinks")
        read.sortKey shouldBe "x"
        read.sortKeys shouldBe mapOf("Drinks" to "y")
        read.template shouldBe "c"
        read.categories shouldBe listOf("en:Food", "en:Drinks", "fr:Food", "fr:Drinks")
        Categorization.of(template("{{catlangname|en|nouns}}"), TEST_CATALOG)?.categories shouldBe
            listOf("English nouns")
        Categorization.of(template("{{topics|xx|Food}}"), TEST_CATALOG) shouldBe null
        Categorization.of(template("{{l|en|cat}}"), TEST_CATALOG) shouldBe null
        topic(english, "Food").plus("Drinks", "Food").toString() shouldBe "{{C|en|Food|Drinks}}"
    }

    @Test
    fun `a categorization needs a language and writes its sort keys back`() {
        assertFailsWith<IllegalArgumentException> {
            Categorization(CategoryFormat.PLAIN, emptyList(), listOf("x"))
        }
        val read = Categorization.of(template("{{C|en|Food|Drinks|sort=x|sort2=y}}"), TEST_CATALOG)!!
        read.toWikitext() shouldBe "{{C|en|Food|Drinks|sort=x|sort2=y}}"
    }

    @Test
    fun `a name in a parameter written with a leading zero is none of the template's names`() {
        Categorization.of(template("{{C|en|03=Cats|Dogs}}"), TEST_CATALOG)?.names shouldBe listOf("Dogs")
    }

    @Test
    fun `a template without a language or with an empty name categorizes nothing`() {
        Categorization.of(template("{{C}}"), TEST_CATALOG) shouldBe null
        Categorization.of(template("{{C| , }}"), TEST_CATALOG) shouldBe null
        Categorization.of(template("{{_|en|x}}"), TEST_CATALOG) shouldBe null
        Categorization.of(template("{{cln|en|nouns}}"))?.categories shouldBe listOf("English nouns")
        Categorization.all(Wikitext.parse("{{cln|en|nouns}} {{C|en|Food}}")).map { it.format } shouldBe
            listOf(CategoryFormat.LANGUAGE_NAME, CategoryFormat.TOPIC)
    }
}
