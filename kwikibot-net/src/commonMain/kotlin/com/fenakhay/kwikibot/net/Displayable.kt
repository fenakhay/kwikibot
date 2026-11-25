package com.fenakhay.kwikibot.net

/**
 * [text] made safe to show on a terminal or write to a log: every control character, C0, DEL and C1, and the
 * Unicode line and paragraph separators, written as a visible `\uXXXX` escape.
 *
 * Text from a wiki, a list service or a configuration file is not the operator's own. A terminal acts on the
 * escape sequences in it: one can move the cursor, rewrite a line already shown, set the window title or, on
 * some terminals, write to the clipboard. A carriage return or a line break can make one log line look like
 * two. Escaped, the text still says what it held, and does nothing.
 *
 * @param text what to show.
 * @param multiline whether line breaks and tabs are kept, for text that runs over lines on purpose, such as a
 *   page's wikitext. A carriage return is escaped either way, since it rewrites the line it ends.
 */
public fun displayable(text: String, multiline: Boolean = false): String {
    if (text.none { needsEscape(it, multiline) }) return text
    return buildString(text.length + ESCAPE_ROOM) {
        for (char in text) {
            if (needsEscape(char, multiline)) {
                append("\\u").append(char.code.toString(HEXADECIMAL).uppercase().padStart(ESCAPE_DIGITS, '0'))
            } else {
                append(char)
            }
        }
    }
}

private fun needsEscape(char: Char, multiline: Boolean): Boolean =
    when {
        multiline && (char == '\n' || char == '\t') -> false
        char.code < FIRST_PRINTABLE -> true
        char.code in DELETE..LAST_C1 -> true
        else -> char == LINE_SEPARATOR || char == PARAGRAPH_SEPARATOR
    }

private const val FIRST_PRINTABLE = 0x20
private const val DELETE = 0x7F
private const val LAST_C1 = 0x9F
private const val LINE_SEPARATOR = ' '
private const val PARAGRAPH_SEPARATOR = ' '
private const val HEXADECIMAL = 16
private const val ESCAPE_DIGITS = 4
private const val ESCAPE_ROOM = 16
