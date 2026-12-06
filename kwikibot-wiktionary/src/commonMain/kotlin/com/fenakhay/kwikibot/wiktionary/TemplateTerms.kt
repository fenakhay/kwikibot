package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.node.Template

/**
 * The value of the parameter [key], read for inline modifiers and cut by [split] if given, or `null` without
 * it.
 */
public fun Template.modifiedValue(
    key: String,
    split: Split? = null,
    options: ParseOptions = ParseOptions.DEFAULT,
): ModifiedValue? = parameter(key)?.let { InlineModifiers.parse(it.value, split, options) }

/**
 * One of a template's items, a term parameter, with the numbered parameters that give it what an inline
 * modifier would: item 2 of `{{syn|en|a|b|t2=x}}` is `b`, and its `t` is `x`.
 *
 * @property index its number among the items, from 1.
 * @property key the parameter it is in.
 * @property value its value, read for inline modifiers.
 * @property numbered its numbered parameters by prefix, `t` for `t2=`, each as the template has it.
 */
public class TemplateItem(
    public val index: Int,
    public val key: String,
    public val value: ModifiedValue,
    public val numbered: Map<String, String>,
) {
    /**
     * What it gives [prefix]: the inline modifier of its term when it has one term that has it, or else its
     * numbered parameter, or `null`.
     */
    public fun effective(prefix: String): String? =
        value.items.singleOrNull()?.get(prefix) ?: numbered[prefix]

    /** The prefixes it gives both ways, inline in one of its terms and as a numbered parameter. */
    public val conflicts: Set<String>
        get() = numbered.keys.filter { prefix -> value.items.any { it.has(prefix) } }.toSet()
}

/**
 * This template's items: its positional parameters from [first] on, item `n` in parameter `first + n - 1`,
 * each with the numbered parameters of [prefixes] that go with it, `t2=` for item 2's `t`. Which parameters
 * hold items, and which prefixes they take, are the template's own and the caller's to say.
 *
 * @param first the parameter the first item is in, `2` in `{{syn|en|a|b}}`.
 * @param prefixes the prefixes whose numbered parameters to read.
 * @param split how each item's value is cut into terms, if it holds several.
 * @param options the wiki's parse options.
 * @param numberedName the name of item `n`'s numbered parameter for a prefix, `t2` by default.
 */
public fun Template.items(
    first: Int,
    prefixes: Set<String>,
    split: Split? = null,
    options: ParseOptions = ParseOptions.DEFAULT,
    numberedName: (String, Int) -> String = { prefix, index -> "$prefix$index" },
): List<TemplateItem> =
    parameters
        .mapNotNull { it.key.toIntOrNull() }
        .filter { it >= first }
        .distinct()
        .sorted()
        .map { position ->
            val index = position - first + 1
            TemplateItem(
                index,
                "$position",
                requireNotNull(modifiedValue("$position", split, options)),
                prefixes
                    .mapNotNull { prefix -> value(numberedName(prefix, index))?.let { prefix to it } }
                    .toMap(),
            )
        }

/**
 * A template after its modifiers were moved between inline modifiers and numbered parameters.
 *
 * @property template the template as it now is.
 * @property skipped what was left where it was, and why, one line each.
 */
public data class Conversion(val template: Template, val skipped: List<String>)

/**
 * This template with the numbered parameters of [prefixes] moved into its items as inline modifiers:
 * `{{syn|en|a| b|t2=x}}` becomes `{{syn|en|a|b<t:x>}}`. An item with several terms is left alone, since its
 * numbered parameters say nothing of which term they are for, and so is a prefix an item already has inline.
 */
public fun Template.withModifiersInline(
    first: Int,
    prefixes: Set<String>,
    split: Split? = null,
    options: ParseOptions = ParseOptions.DEFAULT,
    numberedName: (String, Int) -> String = { prefix, index -> "$prefix$index" },
): Conversion {
    var template = this
    val skipped = mutableListOf<String>()
    for (item in items(first, prefixes, split, options, numberedName).filter { it.numbered.isNotEmpty() }) {
        val term = item.value.items.singleOrNull()
        if (term == null) {
            skipped += "item ${item.index} has ${item.value.size} terms, so its numbered parameters stay"
            continue
        }
        var edited: ModifiedTerm = term
        for ([prefix, text] in item.numbered) {
            val name = numberedName(prefix, item.index)
            if (edited.has(prefix)) skipped += "item ${item.index} has <$prefix:…> already, so $name stays"
            else {
                edited = edited.plus(prefix, text)
                template = template.withoutParameter(name)
            }
        }
        if (edited !== term)
            template = template.withParameter(item.key, item.value.with(0, edited).serialize())
    }
    return Conversion(template, skipped)
}

/**
 * This template with the inline modifiers of [prefixes] moved out of its items into numbered parameters, the
 * other way from [withModifiersInline]. An item with several terms is left alone, and so is a prefix an item
 * gives more than once, gives as a flag, or has a numbered parameter for already.
 */
public fun Template.withModifiersNumbered(
    first: Int,
    prefixes: Set<String>,
    options: ParseOptions = ParseOptions.DEFAULT,
    numberedName: (String, Int) -> String = { prefix, index -> "$prefix$index" },
): Conversion {
    var template = this
    val skipped = mutableListOf<String>()
    for (item in items(first, prefixes, null, options, numberedName)) {
        val term = item.value.items.single()
        var edited = term
        for (prefix in prefixes) {
            val given = term.all(prefix)
            val name = numberedName(prefix, item.index)
            when {
                given.isEmpty() -> continue
                given.size > 1 || given.single().isFlag ->
                    skipped +=
                        "item ${item.index} gives <$prefix> in a way $name cannot hold, so it stays inline"
                prefix in item.numbered ->
                    skipped += "item ${item.index} has $name already, so <$prefix:…> stays"
                else -> {
                    template = template.withParameter(name, given.single().text.orEmpty())
                    edited = edited.without(prefix)
                }
            }
        }
        if (edited !== term) template = template.withParameter(item.key, edited.serialize())
    }
    return Conversion(template, skipped)
}
