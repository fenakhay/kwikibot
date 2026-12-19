package com.fenakhay.kwikibot.wiktionary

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
