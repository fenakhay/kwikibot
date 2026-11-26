package com.fenakhay.kwikibot.net.transport

import com.fenakhay.kwikibot.net.RequestKind
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ApiRequestTest {

    @Test
    fun `a request without an action is refused`() {
        assertFailsWith<IllegalArgumentException> { ApiRequest(mapOf("titles" to "volcano")) }
    }

    @Test
    fun `a parameter given no value is left out`() {
        ApiRequest.of("query", "titles" to "volcano", "continue" to null).params shouldBe
            mapOf("action" to "query", "titles" to "volcano")
    }

    @Test
    fun `a write or anything carrying a secret must be posted`() {
        ApiRequest.of("query", "titles" to "volcano").requiresPost shouldBe false
        ApiRequest.of("edit", "title" to "Foo", kind = RequestKind.WRITE).requiresPost shouldBe true
        ApiRequest.of("login", "lgname" to "FenaBot", "lgpassword" to "p").requiresPost shouldBe true
        ApiRequest.of("query", "watchlisttoken" to "t").requiresPost shouldBe true
    }

    @Test
    fun `a request printed shows no password or token`() {
        val login =
            ApiRequest.of("login", "lgname" to "Bot@task", "lgpassword" to "secret", "lgtoken" to "abc+\\")

        login.toString() shouldNotContain "secret"
        login.toString() shouldNotContain "abc"
        login.toString() shouldContain "Bot@task"
    }
}
