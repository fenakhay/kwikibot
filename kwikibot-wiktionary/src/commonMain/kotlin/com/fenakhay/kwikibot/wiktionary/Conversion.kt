package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.kwikibot.wikitext.node.Template

/**
 * A template after its modifiers were moved between inline modifiers and numbered parameters.
 *
 * @property template the template as it now is.
 * @property skipped what was left where it was, and why, one line each.
 */
public data class Conversion(val template: Template, val skipped: List<String>)
