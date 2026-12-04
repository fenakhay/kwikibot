package com.fenakhay.kwikibot.scripting

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test

/** One line after another, each seeing the ones before. */
class ReplEngineTest {

    /** What the lines run against. */
    class Receiver {
        val greeting: String = "hello"

        fun twice(n: Int): Int = n * 2
    }

    @Test
    fun `lines see what earlier lines declared and the receiver's members`() {
        ReplEngine(Receiver(), IMPORTS).use { engine ->
            engine.eval("val x = 20") shouldBe ReplEngine.Outcome.Nothing
            val value = engine.eval("twice(x) + greeting.length")
            value.shouldBeInstanceOf<ReplEngine.Outcome.Value>()
            value.value shouldBe 45
            value.type shouldBe "kotlin.Int"
        }
    }

    @Test
    fun `a line that fails leaves the ones before it alone`() {
        ReplEngine(Receiver(), IMPORTS).use { engine ->
            engine.eval("val x = 1")
            engine.eval("val y: Int = \"no\"").shouldBeInstanceOf<ReplEngine.Outcome.NotCompiled>()
            engine.eval("y").shouldBeInstanceOf<ReplEngine.Outcome.NotCompiled>()
            engine.eval("error(\"boom\")").shouldBeInstanceOf<ReplEngine.Outcome.Threw>()
            (engine.eval("x + 1") as ReplEngine.Outcome.Value).value shouldBe 2
            (engine.eval("Wikitext.parse(\"{{a}}\").templates().size") as ReplEngine.Outcome.Value)
                .value shouldBe 1
        }
    }
}
