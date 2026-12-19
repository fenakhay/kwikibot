package com.fenakhay.kwikibot.model

import kotlin.jvm.JvmInline

/** A revision id, unique within one wiki. */
@JvmInline
public value class RevisionId(
    /** The revision's own id, which is never reused. */
    public val value: Long
) {
    override fun toString(): String = value.toString()
}
