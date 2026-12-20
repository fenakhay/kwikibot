package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.client.service.CategoryMemberType
import com.fenakhay.kwikibot.client.service.CategorySort
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.title.Namespace
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

/** Listings a test seeds, and the ones it did not seed refusing rather than answering nothing. */
class FakeListServiceTest {

    private val lists =
        FakeListService(
            categoryMembers =
                mapOf("Category:English nouns" to listOf("cat", "Category:Cats", "File:Cat.png", "dog")),
            transclusions = mapOf("col" to listOf("cat", "Talk:cat")),
            backlinks = mapOf("cat" to listOf("kitten")),
            linksFrom = mapOf("kitten" to listOf("cat")),
            specialPages = mapOf("Wantedcategories" to listOf("Category:A", "Category:B", "Category:C")),
        )

    private val wiki = FakeWiki(FakePageService(), lists = lists)

    private suspend fun Flow<PageRef>.titles() = toList().map { it.title.toString() }

    @Test
    fun `a category gives the members it was seeded with by kind`() = runTest {
        val nouns = wiki.ref("English nouns", Namespace.CATEGORY)

        lists.categoryMembers(nouns).titles() shouldBe listOf("Cat", "Dog")
        lists.categoryMembers(nouns, CategoryMemberType.SUBCATEGORY).titles() shouldBe listOf("Category:Cats")
        lists.categoryMembers(nouns, CategoryMemberType.FILE).titles() shouldBe listOf("File:Cat.png")
        lists.categoryMembers(nouns, limit = 1).titles() shouldBe listOf("Cat")
        lists.categoryMembers(wiki.ref("Category:Verbs")).titles() shouldBe emptyList()
    }

    @Test
    fun `transclusions links and special pages come from their maps narrowed and cut`() = runTest {
        lists.transclusions(wiki.ref("Template:Col")).titles() shouldBe listOf("Cat", "Talk:Cat")
        lists.transclusions(wiki.ref("Template:col"), setOf(Namespace.TALK)).titles() shouldBe
            listOf("Talk:Cat")
        lists.backlinks(wiki.ref("Cat")).titles() shouldBe listOf("Kitten")
        lists.linksFrom(wiki.ref("kitten")).titles() shouldBe listOf("Cat")
        lists.specialPage("Wantedcategories", limit = 2).titles() shouldBe listOf("Category:A", "Category:B")
        lists.transclusions(wiki.ref("Template:none")).titles() shouldBe emptyList()
        lists.backlinks(wiki.ref("none")).titles() shouldBe emptyList()
        lists.linksFrom(wiki.ref("none")).titles() shouldBe emptyList()
    }

    @Test
    fun `a listing left out of the seed lists nothing for any page`() = runTest {
        val seeded = FakeListService(categoryMembers = mapOf("Category:English nouns" to listOf("cat")))

        seeded.categoryMembers(wiki.ref("Category:English nouns")).titles() shouldBe listOf("Cat")
        seeded.backlinks(wiki.ref("cat")).titles() shouldBe emptyList()
        seeded.transclusions(wiki.ref("Template:col")).titles() shouldBe emptyList()
        seeded.linksFrom(wiki.ref("cat")).titles() shouldBe emptyList()
    }

    @Test
    fun `a listing the fake does not hold says so`() {
        val page = wiki.ref("cat")
        val refused: List<() -> Any> =
            listOf(
                { lists.allPages() },
                { lists.templatesOn(page) },
                { lists.categoriesOf(page) },
                { lists.filesOn(page) },
                { lists.languageLinksOn(page) },
                { lists.interwikiLinksOn(page) },
                { lists.externalLinksOn(page) },
                { lists.allCategories() },
                { lists.trackingCategories() },
                { lists.allLinkTargets() },
                { lists.allRedirectTargets() },
                { lists.allTransclusionTargets() },
                { lists.allFileUsages() },
                { lists.prefixSearch("c") },
                { lists.search("c") },
                { lists.externalLinkUsage("example.org") },
                { lists.randomPages() },
                { lists.watchlist() },
                { lists.pagesWithProperty("x") },
                { lists.protectedTitles() },
                { lists.backlinks(page, includeRedirects = false) },
                { lists.categoryMembers(wiki.ref("Category:X"), startSortKey = "m") },
            )
        refused.forEach { assertFailsWith<NotImplementedError> { it() } }
        assertFailsWith<NotImplementedError> { lists.allPages() }.message shouldContain "allPages"
        assertFailsWith<NotImplementedError> {
            lists.categoryMembers(wiki.ref("Category:English nouns"), sort = CategorySort.TIMESTAMP)
        }
        assertFailsWith<NotImplementedError> { lists.specialPage("Lonelypages") }
        assertFailsWith<IllegalArgumentException> { FakeListService(backlinks = mapOf("a" to listOf("b|c"))) }
    }

    @Test
    fun `a real service on a mock transport fills a fake wiki's gap`() = runTest {
        val transport = MockTransport {
            MockTransport.json("""{"query":{"logevents":[]},"batchcomplete":true}""")
        }
        val real = transport.wiki()

        real.identity.name shouldBe "TestBot"
        real.info.siteName shouldBe "Test Wiki"
        FakeWiki(FakePageService(), lists = real.lists).lists.categoryMembers(wiki.ref("Category:X")).toList()
        transport.requests.single().params["list"] shouldBe "categorymembers"
    }
}
