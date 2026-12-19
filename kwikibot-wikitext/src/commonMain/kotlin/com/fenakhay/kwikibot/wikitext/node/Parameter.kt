package com.fenakhay.kwikibot.wikitext.node

import com.fenakhay.kwikibot.wikitext.Markup
import com.fenakhay.kwikibot.wikitext.internal.Writer

/**
 * One parameter of a template.
 *
 * @param name the parameter name; for a positional parameter this is the number it was given, which is not
 *   written out.
 * @param value what it was given.
 * @param showKey whether the parameter was written as `name=value` rather than positionally.
 */
public data class Parameter(
    /**
     * The name as written, which for a positional parameter is its number: `{{t|a}}`'s one parameter has the
     * name `1` although no name was written. Writing a parameter back as `name=value` by hand turns a
     * positional one into a named one; [serialize] writes each as it was, [showKey] says which it is, and
     * [rawKey] is `null` for a positional one.
     */
    val name: Markup,
    /** The value as written, markup and all. */
    val value: Markup,
    val showKey: Boolean,
) {
    /**
     * The parameter's name as MediaWiki reads it, comments removed and whitespace trimmed, except that a
     * nested template is kept as written where MediaWiki would expand it. For a positional parameter, its
     * number.
     */
    val key: String
        get() = name.withoutComments().trim()

    /** The name as written, or `null` for a positional parameter, which has none written. */
    val rawKey: String?
        get() = if (showKey) name.serialize() else null

    /** The value as written, whitespace, comments and markup included. */
    val rawValue: String
        get() = value.serialize()

    /** This parameter as wikitext, positional or named as it was written. */
    public fun serialize(): String = Writer.write(this)

    /**
     * Building a parameter without spelling out [showKey].
     *
     * The value is used as given: unlike [Template.withParameter], nothing is escaped, so a positional value
     * holding `=`, or any value holding a `|` outside a link or template, reads back differently once the
     * template is parsed again.
     */
    public companion object {
        /**
         * The positional parameter number [position], written as [value] alone: `{{t|value}}`.
         *
         * @throws IllegalArgumentException if [position] is less than 1.
         */
        public fun positional(position: Int, value: Markup): Parameter {
            require(position >= 1) { "a positional parameter is numbered from 1, not $position" }
            return Parameter(Markup.of(position.toString()), value, showKey = false)
        }

        /** The positional parameter number [position], with [value] as its literal text. */
        public fun positional(position: Int, value: String): Parameter =
            positional(position, Markup.of(value))

        /** The parameter [name], written as `name=value`. */
        public fun named(name: Markup, value: Markup): Parameter = Parameter(name, value, showKey = true)

        /** The parameter [name], written as `name=value`, with [name] and [value] as their literal text. */
        public fun named(name: String, value: String): Parameter = named(Markup.of(name), Markup.of(value))
    }
}
