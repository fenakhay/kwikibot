package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.net.environmentVariable
import kotlin.experimental.ExperimentalNativeApi
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import platform.posix.system

/** The editor run through the system shell on a temporary file, on a thread kept for blocking. */
@OptIn(ExperimentalNativeApi::class)
internal actual fun systemTextEditor(): TextEditor? = TextEditor { text ->
    withContext(Dispatchers.IO) {
        val windows = Platform.osFamily == OsFamily.WINDOWS
        val command = editorCommand(environmentVariable("VISUAL"), environmentVariable("EDITOR"), windows)
        val file = Path(SystemTemporaryDirectory, "kwikibot-edit-${Random.nextLong().toULong()}.wiki")
        try {
            SystemFileSystem.sink(file).buffered().use { it.writeString(text) }
            val quoted = if (windows) "\"$file\"" else "'" + file.toString().replace("'", "'\\''") + "'"
            if (system("$command $quoted") == 0)
                SystemFileSystem.source(file).buffered().use { it.readString() }
            else null
        } finally {
            if (SystemFileSystem.exists(file)) SystemFileSystem.delete(file)
        }
    }
}
