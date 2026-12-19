package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.value.Statement

/** A statement as a write saved it, with the revision the write made. */
public data class SavedStatement(
    /** The statement as the repository has it now, its id included. */
    val statement: Statement,
    /** The entity's revision after the write, for the next write's base revision. */
    val revision: Long,
)
