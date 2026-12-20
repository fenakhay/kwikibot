package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.bot.temporaryDirectory
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path

/** What a state records of a failure whose kind has no name, as an anonymous one on the JVM has none. */
class RunStateJvmTest {

    @Test
    fun `a failure that says nothing and has no name of its kind is recorded as an error`() = runTest {
        val directory = temporaryDirectory("kwikibot-state-jvm")

        RunState(directory).use { state ->
            state.record(PageOutcome.Failed(page("Etna"), object : IllegalStateException() {}), null)
        }

        Path(directory, "failures.tsv").readText() shouldContain "\tfailed\terror\t"
    }
}
