package com.fenakhay.kwikibot.bot.run

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** The editor `--ask` opens on the JVM: a command run on a temporary file. */
class TextEditorJvmTest {

    private val windows = System.getProperty("os.name").startsWith("Windows")

    @Test
    fun `the text is what the command leaves in the file, and nothing when it fails`() = runTest {
        if (windows) return@runTest
        editWith("true", windows = false, text = "lava") shouldBe "lava"
        editWith("printf basalt >", windows = false, text = "lava") shouldBe "basalt"
        editWith("false", windows = false, text = "lava").shouldBeNull()
    }

    @Test
    fun `the editor is the one VISUAL or EDITOR names, or the platform's own`() {
        editorCommand("code -w", "nano", windows = false) shouldBe "code -w"
        editorCommand(" ", "nano", windows = false) shouldBe "nano"
        editorCommand(null, null, windows = false) shouldBe "vi"
        editorCommand(null, "", windows = true) shouldBe "notepad"
        TextEditor.system().shouldNotBeNull()
    }
}
