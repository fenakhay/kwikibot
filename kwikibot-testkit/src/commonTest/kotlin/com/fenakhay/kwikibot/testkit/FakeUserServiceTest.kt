package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.model.user.UserInfo
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

/** The account a test sets, and every other question about users refusing rather than answering nothing. */
class FakeUserServiceTest {

    @Test
    fun `the account is a bot named TestBot with no message waiting unless the test says otherwise`() =
        runTest {
            val users = FakeUserService()

            users.current() shouldBe UserInfo(name = "TestBot", id = 1, groups = listOf("bot"))
            users.account shouldBe users.current()
            users.hasNewMessages() shouldBe false
        }

    @Test
    fun `the account and its waiting message are the ones the test set`() = runTest {
        val admin = UserInfo(name = "Admin", id = 7, groups = listOf("sysop"))
        val users = FakeUserService(admin, newMessages = true)

        users.current() shouldBe admin
        users.hasNewMessages() shouldBe true

        users.newMessages = false
        users.hasNewMessages() shouldBe false
    }

    @Test
    fun `a question the fake does not answer says so naming what was asked`() = runTest {
        val users = FakeUserService()
        val refused: List<Pair<String, suspend () -> Any>> =
            listOf(
                "info" to { users.info(listOf("TestBot")) },
                "contributions" to { users.contributions("TestBot") },
                "block" to { users.block("Vandal", "vandalism") },
                "unblock" to { users.unblock("Vandal") },
                "blocks" to { users.blocks() },
                "allUsers" to { users.allUsers() },
                "changeRights" to { users.changeRights("TestBot", add = setOf("bot")) },
            )

        for ([name, ask] in refused) {
            assertFailsWith<NotImplementedError> { ask() }.message shouldBe
                "FakeUserService does not implement $name. Use the users of a MockTransport.wiki() for it."
        }
    }
}
