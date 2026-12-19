package com.fenakhay.kwikibot.wikibase.value

import kotlin.jvm.JvmInline

/**
 * The identifier of a Wikibase entity: `Q42`, `P31`, `L1`, `L1-F1`, `L1-S1`.
 *
 * Wrapped so an item id cannot be passed where a property id is meant, which is the mistake that makes a
 * statement assert something unintended.
 */
@JvmInline
public value class EntityId(
    /** The id as Wikibase writes it, prefix included: `Q42`, `P31`, `L1-F2`. */
    public val value: String
) {

    init {
        require(value.isNotBlank()) { "entity id must not be blank" }
    }

    /** What kind of entity this identifies, read from its prefix. */
    public val kind: Kind
        get() =
            when {
                value.contains("-F") -> Kind.FORM
                value.contains("-S") -> Kind.SENSE
                value.startsWith("Q") -> Kind.ITEM
                value.startsWith("P") -> Kind.PROPERTY
                value.startsWith("L") -> Kind.LEXEME
                value.startsWith("M") -> Kind.MEDIA_INFO
                else -> Kind.UNKNOWN
            }

    override fun toString(): String = value

    /** The kinds of entity a Wikibase holds. */
    public enum class Kind {
        /** A thing the world contains, `Q42`. */
        ITEM,

        /** Something that can be said about an item, `P31`. */
        PROPERTY,

        /** A word, `L1`. */
        LEXEME,

        /** One inflected form of a lexeme, `L1-F2`. */
        FORM,

        /** One meaning of a lexeme, `L1-S1`. */
        SENSE,

        /** Structured data about a file on Commons, `M123`. */
        MEDIA_INFO,

        /** A prefix this library does not recognise, kept rather than refused. */
        UNKNOWN,
    }
}
