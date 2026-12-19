package com.fenakhay.kwikibot.client.internal

import org.kotlincrypto.hash.sha1.SHA1

/**
 * The marker that keeps [texts] apart when they are expanded in one request: made from the texts themselves,
 * so the same texts are joined the same way every time and a recorded request can be replayed. A marker that
 * one of the texts holds is passed over for the digest of the marker.
 */
internal fun expansionMarker(texts: List<String>, digest: (String) -> String = ::sha1Hex): String {
    val joined = buildString { texts.forEach { append(it.length).append(':').append(it) } }
    var marker = "kwikibot:" + digest(joined).take(MARKER_DIGITS)
    while (texts.any { marker in it }) marker = "kwikibot:" + digest(marker).take(MARKER_DIGITS)
    return marker
}

private fun sha1Hex(text: String): String = SHA1().digest(text.encodeToByteArray()).toHexString()

private const val MARKER_DIGITS = 32
