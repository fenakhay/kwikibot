package com.fenakhay.kwikibot.model

import kotlin.jvm.JvmInline

/** A page id, unique within one wiki. */
@JvmInline
public value class PageId(
    /** The wiki's own id, stable across renames where a title is not. */
    public val value: Long
) {
    override fun toString(): String = value.toString()
}
