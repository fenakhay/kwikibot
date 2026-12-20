package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** `kwikibot wikt`: languages looked up offline, and entries read from the wiki. */
class WiktionaryTest {

    private val wiki =
        MockWiki(
            pages =
                mapOf(
                    "Chat" to
                        "==English==\n\n===Noun===\n{{en-noun}}\n\n# [[talk]]\n{{C|en|Communication}}\n\n" +
                            "==French==\n\n===Noun===\n{{fr-noun|m}}\n\n# [[cat]]\n# [[tomcat]]\n" +
                            "{{cln|fr|nouns}}\n",
                    "Bank" to
                        "==English==\n\n===Etymology 1===\n\n====Noun====\n{{en-noun}}\n\n# [[shore]]\n\n" +
                            "===Etymology 2===\n\n====Verb====\n\n# to [[deposit]]\n",
                    "Note" to "Nothing but prose.",
                    "Qapla" to "==Spoken Elvish==\n\n===Interjection===\n\n# [[success]]\n",
                ),
            answers = { parameters ->
                parameters["text"]
                    ?.takeIf { parameters["action"] == "expandtemplates" }
                    ?.let { text ->
                        val name = text.substringAfter("3=").substringBeforeLast("}}").replace('ō', 'o')
                        """{"expandtemplates":{"wikitext":"$name"}}"""
                    }
            },
        )

    private val environment = CliEnvironment(searchPath = { emptyList() }, engine = wiki.engine)

    private suspend fun onWiki(vararg argv: String) =
        kwikibot(environment)
            .test(
                listOf(*argv, "--contact", "https://example.org/me", "--lang", "en", "--family", "wiktionary")
            )

    @Test
    fun `a language is shown by code or by name without asking a wiki`() = runTest {
        val result = kwikibot(environment).test(listOf("wikt", "lang", "ang", "Old English"))
        result.statusCode shouldBe 0
        result.stdout shouldContain "ang  Old English"
        result.stdout shouldContain "family:"
        wiki.requests shouldBe emptyList()

        val unquoted = kwikibot(environment).test(listOf("wikt", "lang", "Old", "English"))
        unquoted.statusCode shouldBe 0
        unquoted.stdout shouldContain "ang  Old English"

        val missing = kwikibot(environment).test(listOf("wikt", "lang", "xx-none"))
        missing.statusCode shouldBe 1
        missing.stderr shouldContain "no language is called xx-none"
    }

    @Test
    fun `an entry is shown by language with its definitions for the language asked for`() = runTest {
        val all = onWiki("wikt", "entry", "chat")
        all.statusCode shouldBe 0
        all.stdout shouldContain
            "English (en)\n  Noun: 1 definitions  {{en-noun}}\n  categories: en:Communication"
        all.stdout shouldContain "French (fr)"
        all.stdout shouldNotContain "# [[tomcat]]"

        val french = onWiki("wikt", "entry", "chat", "--language", "French")
        french.stdout shouldContain
            "French (fr)\n  Noun: 2 definitions  {{fr-noun|m}}\n    # [[cat]]\n    # [[tomcat]]"
        french.stdout shouldContain "categories: French nouns"
        french.stdout shouldNotContain "English"

        onWiki("wikt", "entry", "chat", "--language", "de").stderr shouldContain "chat has no German section"
    }

    @Test
    fun `languages are shown one by one when they are not one name together and say what they lack`() =
        runTest {
            val two = kwikibot(environment).test(listOf("wikt", "lang", "aes", "oc-lim"))
            two.statusCode shouldBe 0
            val [alsea, limousin] = two.stdout.trimEnd().split("\n\n")
            alsea shouldStartWith "aes  Alsea"
            alsea shouldNotContain "family:"
            alsea shouldNotContain "parent:"
            limousin shouldStartWith "oc-lim  Limousin"
            limousin shouldContain "parent:"

            val oneMissing = kwikibot(environment).test(listOf("wikt", "lang", "ang", "xx-none"))
            oneMissing.statusCode shouldBe 1
            oneMissing.stdout shouldContain "ang  Old English"
            oneMissing.stderr shouldContain "no language is called xx-none"
            wiki.requests shouldBe emptyList()
        }

    @Test
    fun `a language section the catalog does not know is shown by its heading alone`() = runTest {
        val result = onWiki("wikt", "entry", "Qapla")

        result.statusCode shouldBe 0
        result.stdout shouldBe "Spoken Elvish\n  Interjection: 1 definitions\n"
    }

    @Test
    fun `an entry shows its etymologies and every definition when asked for them`() = runTest {
        val bank = onWiki("wikt", "entry", "Bank", "--definitions")

        bank.statusCode shouldBe 0
        bank.stdout shouldContain
            "English (en)\n  2 etymologies\n  Noun: 1 definitions  {{en-noun}}\n    # [[shore]]"
        bank.stdout shouldContain "  Verb: 1 definitions\n    # to [[deposit]]"
        bank.stdout shouldNotContain "categories:"
    }

    @Test
    fun `a missing page a page with no languages and a language nobody knows are refused`() = runTest {
        onWiki("wikt", "entry", "Absent").stderr shouldContain "no such page: Absent"
        onWiki("wikt", "entry", "Note").stderr shouldContain "Note has no language sections"
        val unknown = onWiki("wikt", "entry", "Chat", "--language", "xx-none")
        unknown.statusCode shouldBe 1
        unknown.stderr shouldContain "no language is called xx-none"
    }

    @Test
    fun `a term's page is the one the wiki's rules give and an unattested term needs a star`() = runTest {
        val latin = onWiki("wikt", "page", "Latin", "amō")
        latin.statusCode shouldBe 0
        latin.stdout shouldBe "amō → amo\n"

        val germanic = onWiki("wikt", "page", "gem-pro", "*fehu")
        germanic.stdout shouldBe "*fehu → Reconstruction:Proto-Germanic/fehu\n"

        val bare = onWiki("wikt", "page", "gem-pro", "fehu")
        bare.statusCode shouldBe 1
        bare.stderr shouldContain "needs a leading *"
        onWiki("wikt", "page", "xx-none", "fehu").stderr shouldContain "no language is called xx-none"
    }
}
