package com.fenakhay.kwikibot.client.model.dump

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * The text at [key] of a file the cache keeps, or `null` when it is missing, `null`, or an object or array,
 * as a file another program wrote or someone edited by hand may hold.
 */
internal fun JsonObject.textAt(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

/** The whole number at [key] of a file the cache keeps, or `null` when it holds anything else or nothing. */
internal fun JsonObject.longAt(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull
