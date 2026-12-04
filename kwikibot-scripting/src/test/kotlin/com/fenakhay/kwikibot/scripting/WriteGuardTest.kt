package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.net.RequestKind
import com.fenakhay.kwikibot.net.transport.ApiRequest
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** What the shell lets through to the wiki. */
class WriteGuardTest {

    private val asked = mutableListOf<String>()

    private fun guard(answer: Boolean, saving: Boolean) = WriteGuard { question ->
        asked += question
        answer
    }
        .also { it.saving = saving }

    private val edit =
        ApiRequest.of(
            "edit",
            "title" to "Sandbox",
            "text" to "Hi.",
            "summary" to "test\u001b",
            "token" to "t",
        )

    @Test
    fun `a read-only shell refuses what sends a token or writes and lets reads and logins through`() {
        val guard = guard(answer = true, saving = false)

        assertFailsWith<IllegalStateException> { guard.onSend(edit) }.message shouldContain "read-only"
        assertFailsWith<IllegalStateException> {
            guard.onSend(ApiRequest.of("purge", "titles" to "X").copy(kind = RequestKind.WRITE))
        }
        guard.onSend(ApiRequest.of("query", "titles" to "X"))
        guard.onSend(ApiRequest.of("login", "lgname" to "Bot", "lgtoken" to "x"))
        guard.onSend(ApiRequest.of("logout", "token" to "t"))
        asked shouldBe emptyList()
    }

    @Test
    fun `a saving shell sends a write once it is agreed to and shows what it would do`() {
        guard(answer = true, saving = true).onSend(edit)
        assertFailsWith<IllegalStateException> { guard(answer = false, saving = true).onSend(edit) }

        asked.size shouldBe 2
        asked.first() shouldContain "edit"
        asked.first() shouldContain "title: Sandbox"
        asked.first() shouldContain "text: 3 characters"
        asked.first() shouldContain "summary: test\\u001B"
    }
}
