package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.model.LangCode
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
}
