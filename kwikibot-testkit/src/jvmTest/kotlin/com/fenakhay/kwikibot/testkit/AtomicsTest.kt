package com.fenakhay.kwikibot.testkit

import io.kotest.matchers.shouldBe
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
    fun `an update that answers is made again and answers for what the other writer left`() {
        val reference = AtomicReference("first")
        var beaten = false

        val answer = reference.updateThenAnswer { value ->
            if (!beaten) {
                beaten = true
                reference.store("theirs")
            }
            "$value, then mine" to "replaced $value"
        }

        answer shouldBe "replaced theirs"
        reference.load() shouldBe "theirs, then mine"
    }
}
