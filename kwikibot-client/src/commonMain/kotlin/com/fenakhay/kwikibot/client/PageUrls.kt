package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.model.page.PageRef

/**
 * The address a reader opens [ref] at: the wiki's article path with the title written into it, as MediaWiki
 * writes its own links, spaces as underscores and anything else outside a URL's safe characters
 * percent-encoded. A fragment becomes the anchor.
 *
 * ```
 * wiki.urlOf(wiki.ref("Talk:Ça va?")) == "https://en.wiktionary.org/wiki/Talk:%C3%87a_va%3F"
 * ```
 *
 * @param ref the page, on this wiki.
 * @param scheme how to reach the wiki, which its siteinfo leaves out: `https` unless it is served without
 *   TLS.
 * @throws IllegalArgumentException if [ref] is on another wiki.
 */
public fun Wiki.urlOf(ref: PageRef, scheme: String = "https"): String {
    require(ref.wiki == id) { "${ref.wiki} is not ${id}: ask that wiki for the address of its page" }
    val path = info.articlePath.ifEmpty { "/index.php?title=$1" }
    val title = urlEncoded(info.namespaces.format(ref.title.copy(fragment = null)).replace(' ', '_'))
    val anchor = ref.title.fragment?.let { "#" + urlEncoded(it.replace(' ', '_')) }.orEmpty()
    return "$scheme://${info.server}${path.replace("$1", title)}$anchor"
}

/**
 * [text] percent-encoded as MediaWiki's `wfUrlencode` does: UTF-8, keeping the characters links leave bare.
 */
internal fun urlEncoded(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val unsigned = byte.toInt() and BYTE_MASK
        val char = unsigned.toChar()
        if (unsigned < ASCII_LIMIT && (char.isLetterOrDigit() || char in KEPT)) {
            append(char)
        } else {
            append('%').append(HEX[unsigned shr NIBBLE]).append(HEX[unsigned and NIBBLE_MASK])
        }
    }
}

private const val KEPT = "-_.~;:@$!*(),/"
private const val HEX = "0123456789ABCDEF"
private const val BYTE_MASK = 0xFF
private const val ASCII_LIMIT = 0x80
private const val NIBBLE = 4
private const val NIBBLE_MASK = 0xF
