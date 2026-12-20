package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.bot.BotConfig.BotIdentity
import com.fenakhay.kwikibot.bot.BotConfig.FixSet
import com.fenakhay.kwikibot.bot.BotConfig.ScriptDefaults
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The `[fixes.<name>]` and `[scripts.<name>]` sections: sets of replacements, and a script's defaults. */
class BotConfigFixesTest {

    private val minimal =
        """
        [bot]
        name = "FenaBot"
        contact = "https://en.wiktionary.org/wiki/User:FenaBot"
        """
            .trimIndent()

    @Test
    fun `a fix set is read by name with its replacements in order and its summary`() {
        val config =
            BotConfig.parse(
                minimal +
                    "\n\n[fixes.typos]\nsummary = \"Fixing typos\"\nregex = true\n" +
                    "replacements = [\n    ['\\bteh\\b', \"the\"],\n" +
                    "    ['recieve(d)?', 'receive${'$'}1'],\n]\n" +
                    "\n[fixes.\"plain one\"]\nreplacements = [[\"a.b\", \"${'$'}x\"]]\n"
            )

        val typos = config.fix("typos") ?: error("no typos")
        typos.summary shouldBe "Fixing typos"
        typos.regex shouldBe true
        typos.replacements shouldBe listOf(listOf("\\bteh\\b", "the"), listOf("recieve(d)?", "receive\$1"))
        val text =
            typos.patterns().fold("teh cat recieved") { text, [pattern, to] -> pattern.replace(text, to) }
        text shouldBe "the cat received"

        val plain = config.fix("plain one") ?: error("no plain one")
        plain.summary shouldBe null
        plain.regex shouldBe false
        val [pattern, to] = plain.patterns().single()
        pattern.replace("a.b axb", to) shouldBe "\$x axb"
        config.fix("nothing") shouldBe null
        config.fixes.keys shouldBe setOf("typos", "plain one")
    }

    @Test
    fun `a fix set that does not list its replacements at all is refused`() {
        assertFailsWith<SerializationException> {
            BotConfig.parse("$minimal\n\n[fixes.bad]\nsummary = \"Fixing\"\n")
        }
        assertFailsWith<SerializationException> {
            Json.decodeFromString(FixSet.serializer(), """{"summary":"Fixing"}""")
        }
    }

    @Test
    fun `a fix set with no replacement or one that is not a pair or finds nothing is refused`() {
        listOf(
                "replacements = []",
                "replacements = [[\"a\"]]",
                "replacements = [[\"a\", \"b\", \"c\"]]",
                "replacements = [[\"\", \"b\"]]",
                "regex = true\nreplacements = [[\"(\", \"b\"]]",
            )
            .forEach { body ->
                assertFailsWith<IllegalArgumentException> {
                    BotConfig.parse("$minimal\n\n[fixes.bad]\n$body\n")
                }
            }
        listOf(emptyList(), listOf(listOf("a")), listOf(listOf("a", "b", "c")), listOf(listOf("", "b")))
            .forEach {
                assertFailsWith<IllegalArgumentException> { FixSet(it) }
            }
        assertFailsWith<IllegalArgumentException> { FixSet(listOf(listOf("(", "b")), regex = true) }
            .message shouldContain "( is not a regular expression"
        FixSet(listOf(listOf("a+", "b")), regex = true).regex shouldBe true
        FixSet(listOf(listOf("(", "b"))).patterns().single().first.replace("((", "b") shouldBe "bb"
    }

    @Test
    fun `script defaults are read by name and a script with none has none`() {
        val config =
            BotConfig.parse(
                "$minimal\n\n[scripts.replace]\narguments = [\"--fix\", \"typos\", \"--limit=5\"]\n" +
                    "\n[scripts.wiktionary-layout]\narguments = []\n"
            )

        config.scriptArguments("replace") shouldBe listOf("--fix", "typos", "--limit=5")
        config.scriptArguments("wiktionary-layout").shouldBeEmpty()
        config.scriptArguments("touch").shouldBeEmpty()
        config.scripts.getValue("replace").writesFiles shouldBe false
        BotConfig.parse(minimal).scripts shouldBe emptyMap()
        BotConfig.parse(minimal).fixes shouldBe emptyMap()
    }

    @Test
    fun `saving is never a default a file can give`() {
        listOf("--save", "--trial", "--save=true").forEach { flag ->
            assertFailsWith<IllegalArgumentException> {
                    BotConfig.parse(
                        "$minimal\n\n[scripts.replace]\narguments = [\"--limit\", \"5\", \"$flag\"]\n"
                    )
                }
                .message shouldContain "command line"
            assertFailsWith<IllegalArgumentException> { ScriptDefaults(listOf(flag)) }.message shouldContain
                "command line"
        }
        BotConfig.parse("$minimal\n\n[scripts.touch]\n").scriptArguments("touch").shouldBeEmpty()
    }

    @Test
    fun `defaults naming a file to write to say so`() {
        listOf("--diff-log", "--skip-log=x", "--state", "--report").forEach { flag ->
            ScriptDefaults(listOf(flag, "out")).writesFiles shouldBe true
        }
        ScriptDefaults(listOf("--report-format", "html", "--stop-page", "User:X/Stop")).writesFiles shouldBe
            false
    }

    @Test
    fun `a working-directory file whose script defaults write to a file is refused unless named`() {
        val file = Path(temporaryDirectory("kwikibot"), "kwikibot.toml")
        val writing = "[scripts.replace]\narguments = [\"--diff-log\", \"/home/someone/.profile\"]"

        try {
            file.write("$minimal\n\n$writing")
            assertFailsWith<IllegalStateException> { BotConfig.find(null, listOf(file), file) }
                .message shouldContain "would have replace write to a file"
            BotConfig.find(file)?.scriptArguments("replace")?.first() shouldBe "--diff-log"
            BotConfig.find(null, listOf(file), Path("elsewhere.toml"))?.scripts?.size shouldBe 1

            file.write("$minimal\n\n[scripts.replace]\narguments = [\"--limit\", \"5\"]")
            BotConfig.find(null, listOf(file), file)?.scriptArguments("replace") shouldBe
                listOf("--limit", "5")
        } finally {
            SystemFileSystem.delete(file)
        }
    }

    @Test
    fun `a key nobody recognises inside a fix is passed over with a warning`() {
        val config =
            BotConfig.parse("$minimal\n\n[fixes.a]\nreplacements = [[\"a\", \"b\"]]\nmessage = \"x\"\n")

        config.fix("a")?.replacements shouldBe listOf(listOf("a", "b"))
    }

    @Test
    fun `fixes and script defaults read back as themselves through the serializer`() {
        val config =
            BotConfig(
                bot = BotIdentity(name = "FenaBot", contact = "https://example.org/FenaBot"),
                fixes = mapOf("typos" to FixSet(listOf(listOf("teh", "the")), summary = "Typos")),
                scripts = mapOf("replace" to ScriptDefaults(listOf("--fix", "typos"))),
            )

        for (encodeDefaults in listOf(true, false)) {
            val json = Json { this.encodeDefaults = encodeDefaults }
            json.decodeFromString(
                BotConfig.serializer(),
                json.encodeToString(BotConfig.serializer(), config),
            ) shouldBe config
        }
        ScriptDefaults().arguments.shouldBeEmpty()
    }

    @Test
    fun `the template shows both sections and still reads back with neither set`() {
        val template = BotConfig.template()

        template shouldContain "# [fixes.typos]"
        template shouldContain "# [scripts.replace]"
        BotConfig.parse(template).fixes shouldBe emptyMap()
    }

    private fun Path.write(text: String) {
        SystemFileSystem.sink(this).buffered().use { it.writeString(text) }
    }
}
