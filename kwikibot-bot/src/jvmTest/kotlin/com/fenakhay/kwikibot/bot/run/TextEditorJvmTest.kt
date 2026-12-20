package com.fenakhay.kwikibot.bot.run

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** The editor `--ask` opens on the JVM: a command run on a temporary file. */
class TextEditorJvmTest {

    /**
     * Stands in for the command: writes [written] to the file it is given, if anything, and exits [status].
     */
    private fun command(written: String? = null, status: Int = 0): (List<String>) -> Int = { arguments ->
        written?.let { Files.writeString(Path.of(arguments.last()), it) }
        status
    }

    @Test
    fun `the text is what the command leaves in the file, and nothing when it fails`() = runTest {
        editWith("true", windows = false, text = "lava", run = command()) shouldBe "lava"
        editWith("printf basalt >", windows = false, text = "lava", run = command("basalt")) shouldBe "basalt"
        editWith("false", windows = false, text = "lava", run = command(status = 1)).shouldBeNull()
    }

    @Test
    fun `a real command run through sh leaves its text in the file`() = runTest {
        if (System.getProperty("os.name").startsWith("Windows")) return@runTest
        editWith("true", windows = false, text = "lava", run = ::runAttached) shouldBe "lava"
        editWith("printf basalt >", windows = false, text = "lava", run = ::runAttached) shouldBe "basalt"
        editWith("false", windows = false, text = "lava", run = ::runAttached).shouldBeNull()
    }

    @Test
    fun `an editor that cannot be started leaves nothing`() = runTest {
        editWith("vi", windows = false, text = "lava") { error("no such program") }.shouldBeNull()
    }

    @Test
    fun `the file is handed to sh as an argument, and to cmd quoted in its line`() {
        editorArguments("code -w", windows = false, file = "/tmp/page.wiki") shouldBe
            listOf("sh", "-c", "code -w \"\$1\"", "sh", "/tmp/page.wiki")
        editorArguments("notepad", windows = true, file = "C:\\Temp\\page.wiki") shouldBe
            listOf("cmd", "/c", "notepad \"C:\\Temp\\page.wiki\"")
    }

    @Test
    fun `the editor is the one VISUAL or EDITOR names, or the platform's own`() {
        editorCommand("code -w", "nano", windows = false) shouldBe "code -w"
        editorCommand(" ", "nano", windows = false) shouldBe "nano"
        editorCommand(null, null, windows = false) shouldBe "vi"
        editorCommand(null, "", windows = true) shouldBe "notepad"
        TextEditor.system().shouldNotBeNull()
    }

    @Test
    fun `the editor the environment names is started through the platform's shell`() = runTest {
        val started = mutableListOf<List<String>>()
        val variables = mapOf("EDITOR" to "nano")

        val edited =
            editorOf(windows = true, variables = variables::get) { arguments ->
                    started += arguments
                    0
                }
                .edit("lava")

        edited shouldBe "lava"
        started.single().take(2) shouldBe listOf("cmd", "/c")
        started.single()[2] shouldStartWith "nano \""
    }
}
