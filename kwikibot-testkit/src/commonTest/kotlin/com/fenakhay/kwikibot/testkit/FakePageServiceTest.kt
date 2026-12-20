package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.edit.EditOutcome
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** What a page of the fake says about itself: where it redirects, and what a title that is none names. */
class FakePageServiceTest {

    @Test
    fun `a page whose text is a redirect names its target and the section it points at`() = runTest {
        val pages =
            FakePageService(
                "Vulcan" to "#REDIRECT [[ volcano#Etymology ]]",
                "Lave" to "#REDIRECTION [[Template:lava]]",
                "Volcano" to "==English==",
            )

        pages.content(pages.ref("Vulcan"))?.redirectTarget shouldBe
            Title.Local(Namespace.MAIN, "Volcano", "Etymology")
        pages.content(pages.ref("Lave"))?.redirectTarget shouldBe Title.Local(Namespace.TEMPLATE, "Lava")
        pages.content(pages.ref("Volcano"))?.redirectTarget.shouldBeNull()
    }

    @Test
    fun `a title that is no title names no page`() {
        val pages = FakePageService("Volcano" to "==English==")

        pages.text("").shouldBeNull()
        pages.revision("").shouldBeNull()
        pages.isWatched("") shouldBe false
    }

    @Test
    fun `an edit based on the revision the page is at is saved and one based on an older is a conflict`() =
        runTest {
            val pages = FakePageService("Volcano" to "ash")
            val page = pages.ref("Volcano")

            val saved =
                pages.edit(page) {
                    text = "lava"
                    baseRevision = RevisionId(FakePageService.INITIAL_REVISION)
                }
            val stale =
                pages.edit(page) {
                    text = "magma"
                    baseRevision = RevisionId(FakePageService.INITIAL_REVISION)
                }

            saved shouldBe EditOutcome.Saved(page, RevisionId(2), RevisionId(1))
            stale shouldBe EditOutcome.Conflict(page, "Edit conflict.", RevisionId(2))
            pages.text("Volcano") shouldBe "lava"
        }
}
