package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.scripting.BotScripts
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import java.nio.file.Files
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.test.Test

/** Every script `kwikibot run` knows by name, compiled as it would compile it. */
class BundledScriptsJvmTest {

    @Test
    fun `every bundled script compiles against this version of the library`() {
        BUNDLED_SCRIPTS.shouldNotBeEmpty()
        val directory = Files.createTempDirectory("kwikibot-bundled")
        val errors = BUNDLED_SCRIPTS.flatMap { bundled ->
            val script = directory.resolve("${bundled.name}.bot.kts").toFile()
            script.writeText("if (args.contains(\"--never\")) {\n${bundled.text}\n}\n")
            BotScripts.evaluate(script, emptyArray())
                .reports
                .filter { it.severity == ScriptDiagnostic.Severity.ERROR }
                .map { "${bundled.name}: ${it.render()}" }
        }

        errors.shouldBeEmpty()
    }
}
