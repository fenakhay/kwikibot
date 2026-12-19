package com.fenakhay.kwikibot.bot.source

import com.fenakhay.kwikibot.model.PageId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.testkit.FakePageService
import com.fenakhay.kwikibot.testkit.FakeWiki
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class RepeatingSourceTest {

    private val wiki = WikiId("testwiki")

    private fun ref(text: String) = PageRef(wiki, Title.Local(Namespace.MAIN, text))

    private val fake = FakeWiki(pages = FakePageService(emptyMap(), wiki), id = wiki)

    private fun source(vararg titles: String) = PageSource {
        titles.map { ref(it) }.asFlow()
    }

    @Test
    fun `a page already seen is not emitted again on the next round`() = runTest {
        val repeating = source("a", "b").repeating()

        val emitted = repeating.pages(fake).take(2).toList()

        emitted.map { it.title.text } shouldBe listOf("a", "b")
    }

    @Test
    fun `the next round emits only the pages that are new since the last`() = runTest {
        var round = 0
        val growing = PageSource {
            round++
            listOf("a", "b", "c").take(round + 1).map { ref(it) }.asFlow()
        }

        val emitted = growing.repeating().pages(fake).take(3).toList()

        emitted.map { it.title.text } shouldBe listOf("a", "b", "c")
        round shouldBe 2
    }

    @Test
    fun `a page seen by its title is known again when a listing names it with its id`() = runTest {
        var round = 0
        val source = PageSource {
            round++
            val a = if (round == 1) ref("a") else PageRef(wiki, Title.Local(Namespace.MAIN, "a"), PageId(1))
            listOf(a, ref(if (round == 1) "b" else "c")).asFlow()
        }

        source.repeating().pages(fake).take(3).toList().map { it.title.text } shouldBe listOf("a", "b", "c")
    }

    @Test
    fun `the memory is bounded so a long run does not grow without limit`() = runTest {
        val repeating = source("a", "b", "c").repeating(remember = 2)

        val emitted = repeating.pages(fake).take(4).toList()

        emitted.map { it.title.text } shouldBe listOf("a", "b", "c", "a")
    }
}
