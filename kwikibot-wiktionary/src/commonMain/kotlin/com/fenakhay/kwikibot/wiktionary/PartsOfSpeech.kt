package com.fenakhay.kwikibot.wiktionary

/** The part-of-speech headings English Wiktionary's entry layout, WT:ELE, allows. */
public object PartsOfSpeech {

    /** Every heading taken for a part of speech. */
    public val NAMES: Set<String> =
        setOf(
            "Adjective",
            "Adverb",
            "Ambiposition",
            "Article",
            "Circumposition",
            "Classifier",
            "Conjunction",
            "Contraction",
            "Counter",
            "Determiner",
            "Ideophone",
            "Interjection",
            "Noun",
            "Numeral",
            "Participle",
            "Particle",
            "Postposition",
            "Preposition",
            "Pronoun",
            "Proper noun",
            "Verb",
            "Circumfix",
            "Combining form",
            "Infix",
            "Interfix",
            "Prefix",
            "Root",
            "Suffix",
            "Diacritical mark",
            "Letter",
            "Ligature",
            "Number",
            "Punctuation mark",
            "Syllable",
            "Symbol",
            "Phrase",
            "Proverb",
            "Prepositional phrase",
            "Han character",
            "Hanzi",
            "Kanji",
            "Hanja",
            "Romanization",
            "Logogram",
            "Determinative",
        )

    /** Whether [title] is a part-of-speech heading. */
    public fun isPartOfSpeech(title: String?): Boolean = title?.trim() in NAMES
}
