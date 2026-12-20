package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.NotCoverable
import com.fenakhay.kwikibot.bot.isWindows
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The editor run through `sh`, or `cmd` on Windows, on a temporary file, on a thread kept for blocking. */
internal actual fun systemTextEditor(): TextEditor? =
    editorOf(isWindows(System.getProperty("os.name")), System::getenv, ::runAttached)

/**
 * The editor `VISUAL` or `EDITOR` names in [variables], or the platform's own, started by [run] through `cmd`
 * when [windows] and `sh` otherwise.
 */
internal fun editorOf(
    windows: Boolean,
    variables: (String) -> String?,
    run: (List<String>) -> Int,
): TextEditor = TextEditor { text ->
    editWith(editorCommand(variables("VISUAL"), variables("EDITOR"), windows), windows, text, run)
}

/**
 * [text] as [command] leaves it, run by [run] on a temporary file through `sh`, or `cmd` when [windows], or
 * `null` if it fails or cannot be started.
 */
internal suspend fun editWith(
    command: String,
    windows: Boolean,
    text: String,
    run: (List<String>) -> Int,
): String? =
    withContext(Dispatchers.IO) {
        val file = Files.createTempFile("kwikibot-edit-", ".wiki")
        try {
            Files.writeString(file, text)
            val status = runCatching { run(editorArguments(command, windows, file.toString())) }
            if (status.getOrDefault(-1) == 0) Files.readString(file) else null
        } finally {
            Files.deleteIfExists(file)
        }
    }

/** The command line that opens [file] in [command]: through `cmd` when [windows], and `sh` otherwise. */
internal fun editorArguments(command: String, windows: Boolean, file: String): List<String> =
    if (windows) listOf("cmd", "/c", "$command \"$file\"")
    else listOf("sh", "-c", "$command \"\$1\"", "sh", file)

/** Runs [arguments] as a process on this one's terminal and waits for it, giving its exit status. */
@NotCoverable("starts the editor as a process on the real terminal")
internal fun runAttached(arguments: List<String>): Int =
    ProcessBuilder(arguments).inheritIO().start().waitFor()
