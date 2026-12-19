package com.fenakhay.kwikibot.wikibase

import com.fenakhay.kwikibot.wikibase.entity.Entity

/** A lexeme's form as a write saved it, with the revision the write made. */
public data class SavedForm(
    /** The form as the repository has it now, its id included. */
    val form: Entity.Form,
    /** The lexeme's revision after the write, for the next write's base revision. */
    val revision: Long,
)
