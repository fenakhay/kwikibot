package com.fenakhay.kwikibot.client.model

/** A point on the globe, as GeoData records it for a page. */
public data class Coordinate(
    /** Degrees north, negative for south. */
    val latitude: Double,
    /** Degrees east, negative for west. */
    val longitude: Double,
    /** Which globe, when it is not Earth. */
    val globe: String = "earth",
    /** Whether this is the page's main coordinate rather than one of several it mentions. */
    val isPrimary: Boolean = true,
    /** What is at the point: `city`, `mountain`, `landmark`. */
    val type: String? = null,
)
