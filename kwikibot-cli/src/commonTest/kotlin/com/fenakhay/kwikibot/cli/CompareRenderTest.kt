package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** What `kwikibot compare-render` refuses before it renders anything. */
class CompareRenderTest {

    private val directory = temporaryDirectory("kwikibot-compare")
    private val wiki = MockWiki()

    private suspend fun kwikibot(vararg argv: String) =
        kwikibot(CliEnvironment(searchPath = { emptyList() }, engine = wiki.engine))
            .test(
                listOf(*argv, "--contact", "https://example.org/me", "--lang", "en", "--family", "wiktionary")
            )

    private fun file(name: String): Path =
        Path(directory, name).also { path ->
            SystemFileSystem.sink(path).buffered().use { it.writeString("return {}") }
        }

    @Test
    fun `nothing to try and several files without leave to save them are refused`() = runTest {
        kwikibot("compare-render").stderr shouldContain "--prefix or --module"

        val a = file("a.lua")
        val b = file("b.lua")
        val result = kwikibot("compare-render", "--module", "Module:a=$a", "--module", "Module:b=$b")

        result.statusCode shouldBe 1
        result.stderr shouldContain "pass --save"
        wiki.requests.none {
            it.parameters["action"] == "edit" || it.parameters["action"] == "parse"
        } shouldBe true
        kwikibot("compare-render", "--module", "Module:a").stderr shouldContain "PAGE=FILE"
    }
}
