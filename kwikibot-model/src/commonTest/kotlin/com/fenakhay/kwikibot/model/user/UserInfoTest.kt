package com.fenakhay.kwikibot.model.user

import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.Revision
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.time.Instant

class UserInfoTest {

    @Test
    fun `an account is blocked only while it carries a block`() {
        UserInfo("Vandal", block = BlockInfo(reason = "vandalism")).isBlocked shouldBe true
        UserInfo("Fenakhay").isBlocked shouldBe false
    }

    @Test
    fun `rights and groups are asked for by name`() {
        val bot = UserInfo("KwikiBot", groups = listOf("bot"), rights = listOf("edit", "bot"))

        bot.hasRight("bot") shouldBe true
        bot.hasRight("delete") shouldBe false
        bot.inGroup("bot") shouldBe true
        bot.inGroup("sysop") shouldBe false
    }

    @Test
    fun `nobody has contributed until the wiki names or counts somebody`() {
        Contributors() shouldBe Contributors(users = emptyList(), anonymous = 0)

        val counted = Contributors(listOf(Contributor("Fenakhay", 7)), anonymous = 2)

        counted.users.single().name shouldBe "Fenakhay"
        counted.users.single().id shouldBe 7
        counted.anonymous shouldBe 2
    }

    @Test
    fun `a contribution is an edit to an existing page and not the latest unless the wiki says so`() {
        val page = PageRef(WikiId("enwiktionary"), Title.Local(Namespace.MAIN, "volcano"))
        val revision = Revision(RevisionId(42), timestamp = Instant.parse("2026-08-31T21:43:26Z"))

        val plain = Contribution(page, revision)

        plain.page shouldBe page
        plain.revision shouldBe revision
        plain.isNew shouldBe false
        plain.isTop shouldBe false
        plain.sizeChange shouldBe 0
        Contribution(page, revision, isNew = true, isTop = true, sizeChange = 120).sizeChange shouldBe 120
    }
}
