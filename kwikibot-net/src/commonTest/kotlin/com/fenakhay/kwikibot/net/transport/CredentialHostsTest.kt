package com.fenakhay.kwikibot.net.transport

import io.kotest.matchers.shouldBe
import io.ktor.http.Url
import kotlin.test.Test

/** Which hosts a client sends its login to. */
class CredentialHostsTest {

    @Test
    fun `a wiki allowed twice is allowed and nothing else is`() {
        val hosts = CredentialHosts()
        val wiki = ApiEndpoint("en.wiktionary.org")

        hosts.allow(wiki)
        hosts.allow(wiki)
        hosts.allow(ApiEndpoint("localhost:8080", secure = false))

        (Url("https://EN.wiktionary.org/w/index.php") in hosts) shouldBe true
        (Url("http://localhost:8080/w/api.php") in hosts) shouldBe true
        (Url("http://en.wiktionary.org/w/api.php") in hosts) shouldBe false
        (Url("https://petscan.wmcloud.org/") in hosts) shouldBe false
    }
}
