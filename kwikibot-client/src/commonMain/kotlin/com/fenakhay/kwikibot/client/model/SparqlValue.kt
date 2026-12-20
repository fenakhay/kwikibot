package com.fenakhay.kwikibot.client.model

/**
 * One cell of a SPARQL result.
 *
 * The type is kept because it decides what the value means: a URI is an entity, a literal is text, and
 * reading one as the other is how a query result turns into the wrong edit.
 */
public data class SparqlValue(
    /** The value itself: a URI, a literal, or a blank-node label. */
    val value: String,
    /** `uri`, `literal` or `bnode`. */
    val type: String,
    /** The language of a literal, when it has one. */
    val language: String? = null,
    /** The datatype URI of a typed literal. */
    val dataType: String? = null,
) {
    /**
     * The entity id at the end of a Wikidata URI, or `null` if this is not one.
     *
     * `http://www.wikidata.org/entity/Q42` is how a query returns an item, and `Q42` is what every other part
     * of this library wants.
     */
    public val entityId: String?
        get() = value.takeIf { type == "uri" && ENTITY_URI.containsMatchIn(it) }?.substringAfterLast('/')

    private companion object {
        private val ENTITY_URI = Regex("""/entity/[QPL]\d+$""")
    }
}
