package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.Markup

/**
 * One inline modifier, `<t:a cat>`, or a flag with no value, such as `{{desc}}`'s `<inh>`.
 *
 * @property prefix what it sets: `t`, `tr`, `q`.
 * @property value what it sets it to, markup and all, or `null` for a flag.
 * @property range where it is in the text of the value it was read from.
 */
public class InlineModifier
internal constructor(
    public val prefix: String,
    public val value: Markup?,
    public val range: IntRange,
    private val written: String,
) {
    /** The value as it is written, or `null` for a flag. */
    public val text: String?
        get() = value?.serialize()

    /** Whether it is a flag, `<inh>`, with no value. */
    public val isFlag: Boolean
        get() = value == null

    /**
     * The modifiers written inside its value in doubled brackets, as `<<name:bendo>>` in
     * `<ref:{{R:it:DiPI|bendo}}<<name:bendo>>>`.
     */
    public val subModifiers: List<InlineModifier>
        get() = value?.let { ModifierScanner.subModifiers(it) }.orEmpty()

    /** The first sub-modifier with [prefix], as text, or `null`. */
    public fun sub(prefix: String): String? = subModifiers.firstOrNull { it.prefix == prefix }?.text

    /** Its value without its sub-modifiers, as text: `{{R:it:DiPI|bendo}}` for the reference above. */
    public val main: String?
        get() = value?.let { ModifierScanner.withoutSubModifiers(it) }

    /**
     * Its value read as a term with inline modifiers of its own, or `null` for a flag. `{{es-pr}}` and
     * `{{it-pr}}` write a recording's label so: in `<audio:Es-casa.ogg<a:Madrid>>`, [ModifiedTerm.termText]
     * is `Es-casa.ogg` and `nested["a"]` is `Madrid`. Modifiers in doubled brackets, `<<name:bendo>>`, are
     * [subModifiers], not nested ones; read here they are a problem in [ModifiedTerm.problems].
     */
    public val nested: ModifiedTerm?
        get() = value?.let { InlineModifiers.parseTerm(it) }

    /** The modifier as it is written: `<t:a cat>`. */
    public fun serialize(): String = written

    /** [serialize]. */
    override fun toString(): String = written

    /** Building modifiers. */
    public companion object {
        /**
         * The modifier `<[prefix]:[value]>`, or the flag `<[prefix]>` when [value] is `null`. A `<` or `>` in
         * [value] that would end it early is written `&lt;` or `&gt;`, as Wiktionary asks.
         *
         * @throws IllegalArgumentException if [prefix] is not letters, digits, `+`, `_` and `-`.
         */
        public fun of(prefix: String, value: String?): InlineModifier {
            require(prefix.isNotEmpty() && prefix.all(ModifierScanner::isPrefixChar)) {
                "'$prefix' cannot be a modifier prefix"
            }
            val text = if (value == null) "<$prefix>" else "<$prefix:${ModifierScanner.balanced(value)}>"
            return ModifierScanner.single(text)
        }
    }
}
