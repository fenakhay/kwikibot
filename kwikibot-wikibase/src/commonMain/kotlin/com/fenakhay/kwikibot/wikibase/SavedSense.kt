package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.entity.Entity

/** A lexeme's sense as a write saved it, with the revision the write made. */
public data class SavedSense(
    /** The sense as the repository has it now, its id included. */
    val sense: Entity.Sense,
    /** The lexeme's revision after the write, for the next write's base revision. */
    val revision: Long,
)
