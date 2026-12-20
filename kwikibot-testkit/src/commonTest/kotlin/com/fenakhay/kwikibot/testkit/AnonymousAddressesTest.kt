package com.fenakhay.kwikibot.testkit

import io.kotest.matchers.shouldBe
import io.ktor.http.ContentType
import kotlin.test.Test

/** The answers about an anonymous session that give a recording no address to hide. */
class AnonymousAddressesTest {

    private val addresses = AnonymousAddresses()

    private fun disguised(text: String): String =
        addresses.disguised(text.encodeToByteArray(), ContentType.Application.Json).decodeToString()

    @Test
    fun `an anonymous session not named by a string gives no address to hide`() {
        disguised("""{"query":{"userinfo":{"id":0,"anon":true}}}""")
        disguised("""{"query":{"userinfo":{"id":0,"name":7,"anon":true}}}""")
        disguised("""{"query":{"userinfo":{"id":0,"name":null,"anon":true}}}""")
        disguised("""{"query":{"userinfo":{"id":0,"name":{"hidden":true},"anon":true}}}""")

        disguised("""{"user":"7","other":"null"}""") shouldBe """{"user":"7","other":"null"}"""
    }

    @Test
    fun `a session already named by the address written in its place is passed on as it is`() {
        val answer = """{"query": {"userinfo": {"id": 0, "name": "192.0.2.1", "anon": true}}}"""

        disguised(answer) shouldBe answer
    }
}
