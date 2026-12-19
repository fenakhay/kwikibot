package com.fenakhay.kwikibot.wikitext

import com.fenakhay.kwikibot.wikitext.internal.IdentityMap
import com.fenakhay.kwikibot.wikitext.node.Attribute
import com.fenakhay.kwikibot.wikitext.node.Node
import com.fenakhay.kwikibot.wikitext.node.Parameter

/**
 * Where the pieces of a parsed page sit in its text, from [Markup.ranges].
 *
 * Every range is half-open, `start until end`, and is looked up by identity: ask about the node a query on
 * the same [Markup] returned, not an equal one built elsewhere.
 */
public class SourceRanges internal constructor(private val ranges: IdentityMap<Any, IntRange>) {

    /** Where [node] was written, or `null` if it is not part of the markup these ranges came from. */
    public operator fun get(node: Node): IntRange? = ranges[node]

    /** Where [parameter] was written, its name and `=` included for a named one. */
    public operator fun get(parameter: Parameter): IntRange? = ranges[parameter]

    /** Where [attribute] was written, the whitespace before it included. */
    public operator fun get(attribute: Attribute): IntRange? = ranges[attribute]

    /** Where [markup], such as a parameter's value, was written. */
    public operator fun get(markup: Markup): IntRange? = ranges[markup]
}
