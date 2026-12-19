package com.fenakhay.kwikibot.model.user

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Telling an IP address or range from an account name. */
class IpAddressesTest {

    @Test
    fun `IPv4 and IPv6 addresses are told from account names`() {
        listOf("192.0.2.7", "0.0.0.0", "255.255.255.255", "2001:db8::7", "::", "::1", "fe80::1:2:3:4:5:6")
            .forEach { isIpAddress(it) shouldBe true }
        listOf("1:2:3:4:5:6:7:8", "::ffff:192.0.2.7", "2001:DB8:0:0:0:0:0:1").forEach {
            isIpAddress(it) shouldBe true
        }
        listOf(
                "",
                "Lava",
                "256.0.0.1",
                "1.2.3",
                "1.2.3.4.5",
                "1..2.3",
                "1.2.3.a",
                "1:2:3:4:5:6:7:8:9",
                "1::2::3",
                ":1:2",
                "12345::1",
                "g::1",
                "1:2:3:4:5:6:7::8",
                "::1.2.3.4:5",
                "::999.1.1.1",
                "1:2",
            )
            .forEach { isIpAddress(it) shouldBe false }
    }

    @Test
    fun `a range is an address and a prefix length its family allows`() {
        isIpRange("192.0.2.0/24") shouldBe true
        isIpRange("2001:db8::/32") shouldBe true
        isIpRange("192.0.2.0/33") shouldBe false
        isIpRange("2001:db8::/129") shouldBe false
        isIpRange("192.0.2.0") shouldBe false
        isIpRange("192.0.2.0/") shouldBe false
        isIpRange("192.0.2.0/-1") shouldBe false
        isIpRange("Lava/24") shouldBe false
    }

    @Test
    fun `a prefix length too long to be a number is not a range`() {
        isIpRange("192.0.2.0/99999999999") shouldBe false
    }

    @Test
    fun `an IPv4 tail that is not at the end and a group holding punctuation are not addresses`() {
        isIpAddress("1.2.3.4::") shouldBe false
        isIpAddress("1.2::1") shouldBe false
        isIpAddress("-1::2") shouldBe false
    }
}
