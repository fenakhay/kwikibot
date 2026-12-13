package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** The address a reader opens a page at. */
class PageUrlsTest {

    private val wiki = FakeWiki(pages = FakePageService())

    private fun ref(namespace: Namespace, text: String, fragment: String? = null) =
        PageRef(wiki.id, Title.Local(namespace, text, fragment))

    @Test
    fun `a page's address is the article path with its title written as MediaWiki links it`() {
        wiki.urlOf(ref(Namespace.MAIN, "Ça va?")) shouldBe "https://test.example.org/wiki/%C3%87a_va%3F"
        wiki.urlOf(ref(Namespace.TALK, "A (b), c/d")) shouldBe "https://test.example.org/wiki/Talk:A_(b),_c/d"
        wiki.urlOf(ref(Namespace.MAIN, "A&B=C+D#E"), scheme = "http") shouldBe
            "http://test.example.org/wiki/A%26B%3DC%2BD%23E"
        wiki.urlOf(ref(Namespace.MAIN, "Lava", fragment = "Old Norse")) shouldBe
            "https://test.example.org/wiki/Lava#Old_Norse"
    }

    @Test
    fun `a page on another wiki has no address here`() {
        assertFailsWith<IllegalArgumentException> {
            wiki.urlOf(PageRef(WikiId("otherwiki"), Title.Local(Namespace.MAIN, "Lava")))
        }
    }
}
