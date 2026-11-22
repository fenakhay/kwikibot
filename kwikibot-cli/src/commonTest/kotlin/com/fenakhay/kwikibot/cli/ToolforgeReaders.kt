package com.fenakhay.kwikibot.cli

/** One piece of a double-quoted YAML scalar: a `\u` escape, another escape, or a character as it is. */
private val YAML_PIECE = Regex("""\\u[0-9a-fA-F]{4}|\\[\s\S]|[^\\]""")

/**
 * One piece of a shell line: a single-quoted string, an escaped single quote, a plain word, the spaces
 * between words, or any other character, which is refused.
 */
private val SHELL_PIECE = Regex("""'[^']*'|\\'|[A-Za-z0-9_@%+:,./-]+| +|[\s\S]""")

/** A word the shell takes as it is. */
private val PLAIN_WORD = Regex("[A-Za-z0-9_@%+:,./-]+")

/**
 * What a double-quoted YAML scalar holds, reading the escapes [yamlString] writes and refusing a quote or a
 * control character left unescaped.
 */
internal fun readYamlString(scalar: String): String {
    check(scalar.length >= 2 && scalar.startsWith('"') && scalar.endsWith('"')) {
        "not double-quoted: $scalar"
    }
    val body = scalar.substring(1, scalar.length - 1)
    val pieces = YAML_PIECE.findAll(body).map { it.value }.toList()
    check(pieces.sumOf { it.length } == body.length) { "a lone backslash in $scalar" }
    return pieces.joinToString("") { readYamlPiece(it, scalar) }
}

/** What one piece of [scalar] stands for. */
private fun readYamlPiece(piece: String, scalar: String): String =
    when {
        piece.startsWith("\\u") -> piece.drop(2).toInt(16).toChar().toString()
        piece.startsWith('\\') -> yamlEscapes[piece[1]] ?: error("unknown escape $piece in $scalar")
        else -> piece.also { check(it != "\"" && it[0] >= ' ') { "an unescaped '$it' in $scalar" } }
    }

/** The one-letter escapes [yamlString] writes, and what each stands for. */
private val yamlEscapes = mapOf('\\' to "\\", '"' to "\"", 'n' to "\n", 'r' to "\r", 't' to "\t")

/**
 * The words `/bin/sh` splits [line] into, for a line of plain words, single-quoted strings and escaped single
 * quotes only. Anything else the shell would treat specially is refused.
 */
internal fun splitShell(line: String): List<String> {
    val words = mutableListOf<String>()
    var word: StringBuilder? = null
    for (piece in SHELL_PIECE.findAll(line).map { it.value }) {
        if (piece[0] == ' ') {
            word?.let { words += it.toString() }
            word = null
        } else {
            word = (word ?: StringBuilder()).append(readShellPiece(piece, line))
        }
    }
    word?.let { words += it.toString() }
    return words
}

/** What one piece of [line] stands for. */
private fun readShellPiece(piece: String, line: String): String =
    when {
        piece.length >= 2 && piece.startsWith('\'') && piece.endsWith('\'') ->
            piece.substring(1, piece.length - 1)
        piece == "\\'" -> "'"
        PLAIN_WORD.matches(piece) -> piece
        else -> error("an unquoted '$piece' in $line")
    }
