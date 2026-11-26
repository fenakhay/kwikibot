package com.fenakhay.kwikibot.net.cache

import com.fenakhay.kwikibot.net.temporaryDirectory
import com.fenakhay.kwikibot.net.transport.ApiRequest
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Which requests a cache tells apart, and which it never keeps. */
class ResponseCacheKeysTest {

    private val answer: JsonObject = Json.parseToJsonElement("""{"ok":1}""").jsonObject

    @Test
    fun `a value holding an ampersand is not another parameter`() = runTest {
        val cache = DiskCache(temporaryDirectory("kwikibot-cache-keys"))

        cache.put(ApiRequest.of("query", "titles" to "Foo&tllimit=max"), answer)

        cache.get(ApiRequest.of("query", "titles" to "Foo", "tllimit" to "max")).shouldBeNull()
    }

    @Test
    fun `a scope holding a bar is not two scopes`() = runTest {
        val cache = DiskCache(temporaryDirectory("kwikibot-cache-keys"))
        val read = ApiRequest.of("query", "titles" to "Foo")

        cache.scopedTo("a|b").put(read, answer)

        cache.scopedTo("a").scopedTo("b").get(read).shouldBeNull()
        cache.scopedTo("a|b").get(read) shouldBe answer
    }

    @Test
    fun `a token is never cached however it is asked for`() {
        listOf(
                ApiRequest.of("query", "meta" to "userinfo|tokens"),
                ApiRequest.of("query", "meta" to "tokens|siteinfo"),
                ApiRequest.of("centralauthtoken"),
            )
            .forEach { ResponseCache.isCacheable(it) shouldBe false }
        ResponseCache.isCacheable(ApiRequest.of("query", "meta" to "userinfo|siteinfo")) shouldBe true
    }
}
