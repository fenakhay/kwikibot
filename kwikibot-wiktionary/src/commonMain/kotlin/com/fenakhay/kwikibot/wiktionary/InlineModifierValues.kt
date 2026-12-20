package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Wikitext
import com.fenakhay.polyglossa.Catalog
import com.fenakhay.polyglossa.Language
import com.fenakhay.polyglossa.Script

/** Its gloss, `<t:…>`, or else `<gloss:…>`, which `Module:parameter utilities` takes as the same. */
public val ModifiedTerm.gloss: String?
    get() = this["t"] ?: this["gloss"]

/** Its transliteration, `<tr:…>`. */
public val ModifiedTerm.transliteration: String?
    get() = this["tr"]

/** Its transcription, `<ts:…>`. */
public val ModifiedTerm.transcription: String?
    get() = this["ts"]

/** Its display text, `<alt:…>`. */
public val ModifiedTerm.alt: String?
    get() = this["alt"]

/** Its part of speech, `<pos:…>`. */
public val ModifiedTerm.partOfSpeech: String?
    get() = this["pos"]

/** Its literal meaning, `<lit:…>`. */
public val ModifiedTerm.literal: String?
    get() = this["lit"]

/** Its non-gloss text, `<ng:…>`. */
public val ModifiedTerm.nonGloss: String?
    get() = this["ng"]

/** Its sense id, `<id:…>`. */
public val ModifiedTerm.senseId: String?
    get() = this["id"]

/** Its genders and numbers, `<g:m,f>`, cut at commas with any spaces around them. */
public val ModifiedTerm.genders: List<String>
    get() =
        this["g"]
            ?.let { written -> written.split(',').map { it.trim() }.filter { it.isNotEmpty() } }
            .orEmpty()

/** The script its `<sc:…>` names, among the scripts of [catalog], or `null`. */
public fun ModifiedTerm.script(catalog: Catalog = Catalog.BUNDLED): Script? =
    this["sc"]?.let { catalog.script(it.trim()) }

/** The language its `<lang:…>` names, among the languages of [catalog], or `null`. */
public fun ModifiedTerm.language(catalog: Catalog = Catalog.BUNDLED): Language? =
    this["lang"]?.let { catalog[it.trim()] }

/** Its left qualifiers, `<q:…>`, in order. */
public val ModifiedTerm.qualifiers: List<String>
    get() = texts("q")

/** Its right qualifiers, `<qq:…>`, in order. */
public val ModifiedTerm.rightQualifiers: List<String>
    get() = texts("qq")

/**
 * Its left labels, `<l:…>`: each modifier's labels cut at commas as `Module:labels` cuts them, a comma
 * followed by a space and anything in angle or square brackets, `<<…>>` included, staying in its label.
 */
public val ModifiedTerm.labels: List<String>
    get() = listed("l")

/** Its right labels, `<ll:…>`, cut as [labels] are. */
public val ModifiedTerm.rightLabels: List<String>
    get() = listed("ll")

/** Its left accent qualifiers, `<a:…>`, cut as [labels] are. */
public val ModifiedTerm.accents: List<String>
    get() = listed("a")

/** Its right accent qualifiers, `<aa:…>`, cut as [labels] are. */
public val ModifiedTerm.rightAccents: List<String>
    get() = listed("aa")

/**
 * Its references, `<ref:…>`: each modifier's value cut at ` !!! `, each piece with the name and the group its
 * `<<name:…>>` and `<<group:…>>` give.
 */
public val ModifiedTerm.references: List<Reference>
    get() =
        all("ref").flatMap { modifier ->
            InlineModifiers.parse(modifier.value ?: return@flatMap emptyList(), Split.on(REFERENCES))
                .items
                .map {
                    val written = Wikitext.parse(it.serialize())
                    Reference(
                        ModifierScanner.withoutSubModifiers(written).trim(),
                        ModifierScanner.subModifiers(written)
                            .firstOrNull { sub -> sub.prefix == "name" }
                            ?.text,
                        ModifierScanner.subModifiers(written)
                            .firstOrNull { sub -> sub.prefix == "group" }
                            ?.text,
                    )
                }
        }

/**
 * One reference given in a `<ref:…>` modifier, as `<ref name="…" group="…">` would give it.
 *
 * @property text what the reference says, empty for one that only names an earlier one.
 * @property name its `<<name:…>>`, or `null`.
 * @property group its `<<group:…>>`, or `null`.
 */
public data class Reference(val text: String, val name: String?, val group: String?)

private const val REFERENCES = " !!! "

private fun ModifiedTerm.texts(prefix: String): List<String> = all(prefix).map { it.text.orEmpty() }

private fun ModifiedTerm.listed(prefix: String): List<String> =
    all(prefix).flatMap { modifier ->
        val value = modifier.value ?: return@flatMap emptyList()
        InlineModifiers.parse(value, Split.COMMA)
            .items
            .map { it.serialize().trim() }
            .filter { it.isNotEmpty() }
    }
