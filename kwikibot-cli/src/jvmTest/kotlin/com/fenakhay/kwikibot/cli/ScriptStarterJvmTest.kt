package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.scripting.BotScripts
import io.kotest.matchers.collections.shouldBeEmpty
import java.nio.file.Files
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.test.Test

/** The starter `kwikibot init-script` writes, compiled as `kwikibot run` would compile it. */
class ScriptStarterJvmTest {

    @Test
    fun `the starter script compiles against this version of the library`() {
        val script = Files.createTempDirectory("kwikibot-starter").resolve("starter.bot.kts").toFile()
        script.writeText("if (args.contains(\"--never\")) {\n$SCRIPT_STARTER\n}\n")

        val result = BotScripts.evaluate(script, emptyArray())

        result.reports
            .filter { it.severity == ScriptDiagnostic.Severity.ERROR }
            .map { it.render() }
            .shouldBeEmpty()
    }
}
