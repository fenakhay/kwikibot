package com.fenakhay.kwikibot.bot

import io.kotest.matchers.shouldBe
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.Test

/**
 * The second try of an update that lost to another writer, and of a lock another holder kept, which an
 * attempt that fails at first stands in for. Run where there are threads to lose to: JavaScript has one, and
 * its atomics never try again.
 */
@OptIn(ExperimentalAtomicApi::class)
class AtomicsTest {

    @Test
    fun `an update that hands back what it made is made again on what the other writer left`() {
        val reference = AtomicReference("first")
        var beaten = false

        val made = reference.updateThenFetch { value ->
            if (!beaten) {
                beaten = true
                reference.store("theirs")
            }
            "$value, then mine"
        }

        made shouldBe "theirs, then mine"
        reference.load() shouldBe "theirs, then mine"
    }

    @Test
    fun `an attempt that fails is made again until one succeeds`() {
        var attempts = 0

        untilDone { ++attempts == 3 }

        attempts shouldBe 3
    }
}
