package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.nodeModule
import com.fenakhay.kwikibot.net.environmentVariable
import kotlin.random.Random

/** The editor run through Node's shell on a temporary file; a browser has none. */
internal actual fun systemTextEditor(): TextEditor? {
    val process: dynamic = js("typeof process === 'undefined' ? null : process")
    if (process == null || process.versions?.node == null) return null
    return TextEditor { text ->
        val fs = nodeModule("fs")
        val windows = process.platform == "win32"
        val command = editorCommand(environmentVariable("VISUAL"), environmentVariable("EDITOR"), windows)
        val file: String =
            nodeModule("path")
                .join(nodeModule("os").tmpdir(), "kwikibot-edit-${Random.nextLong().toULong()}.wiki")
        try {
            fs.writeFileSync(file, text, "utf8")
            val quoted = if (windows) "\"$file\"" else "'" + file.replace("'", "'\\''") + "'"
            val options: dynamic = js("({})")
            options.shell = true
            options.stdio = "inherit"
            val result = nodeModule("child_process").spawnSync("$command $quoted", options)
            if (result.status == 0) fs.readFileSync(file, "utf8") as String else null
        } finally {
            if (fs.existsSync(file) as Boolean) fs.unlinkSync(file)
        }
    }
}
