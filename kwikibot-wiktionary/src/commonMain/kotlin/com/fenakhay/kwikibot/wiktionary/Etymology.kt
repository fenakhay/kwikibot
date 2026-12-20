package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.ops.Section
import com.fenakhay.polyglossa.Language

/**
 * An etymology section, and the parts of speech under it, as an entry with several etymologies has them.
 *
 * @property section the section itself.
 */
public class Etymology(public val section: Section) {

    /** Its number, `2` for `===Etymology 2===`, or `null` for one with none. */
    public val number: Int?
        get() = section.title?.let { it.substringAfter("Etymology", "").trim().toIntOrNull() }

    /** What it says, as wikicode, without the sections under it. */
    public val text: Markup
        get() = section.content

    /** The parts of speech under it. */
    public fun partsOfSpeech(language: Language? = null): List<PartOfSpeech> =
        section
            .all()
            .filter { it !== section && PartsOfSpeech.isPartOfSpeech(it.title) }
            .map { PartOfSpeech(it, language) }
            .toList()
}
