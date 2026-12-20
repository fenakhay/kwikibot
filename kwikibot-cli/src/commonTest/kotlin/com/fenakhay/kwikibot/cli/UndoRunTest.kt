package com.fenakhay.kwikibot.cli

import com.github.ajalt.clikt.command.test
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** What `kwikibot undo-run` does with a run's state. */
class UndoRunTest {

    private val directory = temporaryDirectory("kwikibot-undo-cli")
    private val wiki =
        MockWiki(
            pages = mapOf("Volcano" to "==English==", "Lava" to "==English=="),
            answers = { parameters ->
                when {
                    parameters["meta"] == "tokens" && parameters["type"] != "login" ->
                        """{"query":{"tokens":{"csrftoken":"csrf+\\"}}}"""
                    parameters["action"] == "edit" && parameters["title"] == "Volcano" ->
                        """{"edit":{"result":"Failure","captcha":{"type":"image","id":"123","url":"/c"}}}"""
                    parameters["action"] == "edit" ->
                        """{"edit":{"result":"Success","pageid":1,"title":"Lava","oldrevid":9001,
                        "newrevid":9002,"newtimestamp":"2026-11-07T00:00:00Z"}}"""
                    else -> null
                }
            },
        )

    private suspend fun kwikibot(vararg argv: String) =
        kwikibot(CliEnvironment(searchPath = { emptyList() }, engine = wiki.engine))
            .test(
                listOf(*argv, "--contact", "https://example.org/me", "--lang", "en", "--family", "wiktionary")
            )

    private fun saves(text: String) {
        SystemFileSystem.sink(Path(directory, "saves.jsonl")).buffered().use { it.writeString(text) }
    }

    @Test
    fun `a state with no saves is refused`() = runTest {
        val result = kwikibot("undo-run", "--state", "$directory")

        result.statusCode shouldBe 1
        result.stderr shouldContain "no saves.jsonl"
    }

    @Test
    fun `a dry run lists what it cannot undo and changes nothing and saving needs a login`() = runTest {
        saves("{\"title\":\"Volcano\",\"namespace\":0,\"text\":\"Volcano\",\"revision\":7}\n")

        val result = kwikibot("undo-run", "--state", "$directory")

        result.statusCode shouldBe 1
        result.stdout shouldContain "1 created by the run, left for deleting by hand:\n  Volcano"
        wiki.requests.none { it.parameters["action"] == "edit" } shouldBe true
        kwikibot("undo-run", "--state", "$directory", "--save").stderr shouldContain "log in to undo"
    }

    @Test
    fun `a dry run that could undo every page succeeds`() = runTest {
        saves("{\"title\":\"Lava\",\"namespace\":0,\"text\":\"Lava\",\"revision\":9001,\"previous\":9000}\n")

        val result = kwikibot("undo-run", "--state", "$directory")

        result.statusCode shouldBe 0
        result.stdout shouldBe "1 would undo, given --save:\n  Lava\n"
    }

    @Test
    fun `saving undoes each page it can and lists those the wiki refused with why`() = runTest {
        saves(
            "{\"title\":\"Lava\",\"namespace\":0,\"text\":\"Lava\",\"revision\":9001,\"previous\":9000}\n" +
                "{\"title\":\"Volcano\",\"namespace\":0,\"text\":\"Volcano\",\"revision\":9001,\"previous\":9000}\n"
        )

        val result =
            kwikibot(
                "undo-run",
                "--state",
                "$directory",
                "--save",
                "--summary",
                "Reverting",
                "--account",
                "Bot",
                "--bot-name",
                "task",
                "--password",
                "secret",
            )

        result.statusCode shouldBe 1
        result.stdout shouldStartWith "1 undone:\n  Lava\n1 refused:\n  Volcano\n  Volcano: "
        val undos = wiki.requests.map { it.parameters }.filter { it["action"] == "edit" }
        undos.map { it["title"] to it["undo"] } shouldBe listOf("Lava" to "9001", "Volcano" to "9001")
        undos.map { it["summary"] }.toSet() shouldBe setOf("Reverting")
    }
}
