package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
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
                            "==French==\n\n===Noun===\n{{fr-noun|m}}\n\n# [[cat]]\n# [[tomcat]]\n{{cln|fr|nouns}}\n"
                )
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
}
