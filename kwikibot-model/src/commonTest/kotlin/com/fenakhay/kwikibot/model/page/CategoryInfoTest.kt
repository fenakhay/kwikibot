package com.fenakhay.kwikibot.model.page

import com.fenakhay.kwikibot.model.LangCode
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class CategoryInfoTest {

    @Test
    fun `a category is shown on its members unless the wiki hides it`() {
        val counted = CategoryInfo(size = 12, pages = 9, files = 1, subcategories = 2)

        counted.hidden shouldBe false
        counted.size shouldBe counted.pages + counted.files + counted.subcategories
        CategoryInfo(0, 0, 0, 0, hidden = true).hidden shouldBe true
    }

    @Test
    fun `a link to another wiki has an address and names only when the wiki gave them`() {
        val bare = LanguageLink(LangCode("fr"), "Volcan")

        bare.code shouldBe LangCode("fr")
        bare.title shouldBe "Volcan"
        bare.url shouldBe null
        bare.autonym shouldBe null
        bare.name shouldBe null
        InterwikiLink("w", "Volcano").url shouldBe null
        InterwikiLink("w", "Volcano", "https://en.wikipedia.org/wiki/Volcano") shouldBe
            InterwikiLink(prefix = "w", title = "Volcano", url = "https://en.wikipedia.org/wiki/Volcano")
    }
}
