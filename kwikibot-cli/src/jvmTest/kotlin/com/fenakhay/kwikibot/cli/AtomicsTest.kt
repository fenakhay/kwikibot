package com.fenakhay.kwikibot.cli

import io.kotest.matchers.shouldBe
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.Test

/** The second try of an update that lost to another writer, run where there are threads to lose to. */
@OptIn(ExperimentalAtomicApi::class)
class AtomicsTest {

    @Test
    fun `an update that hands back what it replaced is made again on what the other writer left`() {
        val number = AtomicInt(1)
        var beaten = false

        val replaced = number.fetchThenUpdate { value ->
            if (!beaten) {
                beaten = true
                number.store(5)
            }
            value * 10
        }

        replaced shouldBe 5
        number.load() shouldBe 50
    }
}
