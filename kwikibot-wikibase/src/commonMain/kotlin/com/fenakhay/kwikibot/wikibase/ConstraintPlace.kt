package com.fenakhay.kwikibot.wikibase

/** Where on a statement the snak a constraint was checked on is. */
public enum class ConstraintPlace {
    /** The statement's main snak. */
    MAIN,

    /** One of the statement's qualifiers. */
    QUALIFIER,

    /** A snak in one of the statement's references. */
    REFERENCE,
}
