package com.fenakhay.kwikibot.bot.run

import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The editor run through `sh`, or `cmd` on Windows, on a temporary file, on a thread kept for blocking. */
internal actual fun systemTextEditor(): TextEditor? = TextEditor { text ->
    val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")
    editWith(editorCommand(System.getenv("VISUAL"), System.getenv("EDITOR"), windows), windows, text)
}

/**
 * [text] as [command] leaves it, run on a temporary file through `sh`, or `cmd` when [windows], or `null` if
 * it fails or cannot be started.
 */
internal suspend fun editWith(command: String, windows: Boolean, text: String): String? =
    withContext(Dispatchers.IO) {
        val file = Files.createTempFile("kwikibot-edit-", ".wiki")
        try {
            Files.writeString(file, text)
            val builder =
                if (windows) ProcessBuilder("cmd", "/c", "$command \"$file\"")
                else ProcessBuilder("sh", "-c", "$command \"\$1\"", "sh", file.toString())
            val status = runCatching { builder.inheritIO().start().waitFor() }.getOrDefault(-1)
            if (status == 0) Files.readString(file) else null
        } finally {
            Files.deleteIfExists(file)
        }
    }
