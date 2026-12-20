package com.fenakhay.kwikibot.cli

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** How the JVM ends once a command has run: only a failure ends it there and then. */
class ExitJvmTest {

    private class Ended(val status: Int) : RuntimeException()

    @Test
    fun `a failure ends the process with its status and a success leaves it running`() {
        assertFailsWith<Ended> { exitWith(3) { throw Ended(it) } }.status shouldBe 3

        exitWith(0) { throw Ended(it) }
    }
}
