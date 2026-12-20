package com.fenakhay.kwikibot.fleet

import io.kotest.matchers.shouldBe
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.Test

/**
 * The second try of an update that lost to another writer, which a transform that writes under itself stands
 * in for. Run where there are threads to lose to: JavaScript has one, and its atomics never try again.
 */
@OptIn(ExperimentalAtomicApi::class)
class AtomicsTest {

    @Test
    fun `an update that lost to another writer is made again on what that writer left`() {
        val reference = AtomicReference("first")
        var beaten = false

        val replaced = reference.fetchThenUpdate { value ->
            if (!beaten) {
                beaten = true
                reference.store("theirs")
            }
            "$value, then mine"
        }

        replaced shouldBe "theirs"
        reference.load() shouldBe "theirs, then mine"
    }

    @Test
    fun `an update that hands back what it made is made again the same way`() {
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
    fun `a number changed under another writer is changed again from what that writer left`() {
        val number = AtomicLong(1L)
        var beaten = false

        number.change { value ->
            if (!beaten) {
                beaten = true
                number.store(10L)
            }
            value + 1
        }

        number.load() shouldBe 11L
    }
}
