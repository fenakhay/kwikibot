package com.fenakhay.kwikibot.cli

/**
 * A word that means itself to `/bin/sh` unquoted: nothing the shell expands, splits, redirects or reads as an
 * assignment.
 */
private val PLAIN_SHELL_WORD = Regex("[A-Za-z0-9_@%+:,./-]+")

/** How many hexadecimal digits a YAML `\u` escape has. */
private const val ESCAPE_DIGITS = 4

/** The radix of the digits of a YAML escape. */
private const val HEXADECIMAL = 16

/**
 * [word] as one word for `/bin/sh`: itself when it is plainly safe, otherwise in single quotes, where the
 * shell expands nothing, with each single quote in it written `'\''`.
 */
internal fun shellWord(word: String): String =
    if (PLAIN_SHELL_WORD.matches(word)) word else "'" + word.replace("'", "'\\''") + "'"

/**
 * [text] as a double-quoted YAML scalar, which reads back as exactly [text]: backslashes, double quotes, line
 * breaks and every other character YAML does not take as it is are escaped.
 */
internal fun yamlString(text: String): String = buildString {
    append('"')
    for (char in text) append(yamlEscape(char) ?: char)
    append('"')
}

/** How [char] is written inside a double-quoted YAML scalar, or `null` when it is written as it is. */
private fun yamlEscape(char: Char): String? =
    when {
        char == '\\' -> "\\\\"
        char == '"' -> "\\\""
        char == '\n' -> "\\n"
        char == '\r' -> "\\r"
        char == '\t' -> "\\t"
        char.isYamlSpecial() -> "\\u" + char.code.toString(HEXADECIMAL).padStart(ESCAPE_DIGITS, '0')
        else -> null
    }

/**
 * Whether YAML would not take [this] as it is in a scalar: a control character, which it refuses, or a
 * character it reads as a line break.
 */
private fun Char.isYamlSpecial(): Boolean =
    this < ' ' || this in '\u007F'..'\u009F' || this == '\u2028' || this == '\u2029' || this >= '\uFFFE'
