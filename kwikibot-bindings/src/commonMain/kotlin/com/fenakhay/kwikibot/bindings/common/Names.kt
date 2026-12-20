package com.fenakhay.kwikibot.bindings.common

import com.fenakhay.kwikibot.wikibase.value.EntityId

/** The entries a binding does not spell as plain kebab-case, with how it spells them. */
private val SPELLED_APART: Map<Enum<*>, String> = mapOf(EntityId.Kind.MEDIA_INFO to "mediainfo")

/**
 * [Enum.name] as a binding spells it: `NEWEST_FIRST` is `"newest-first"`, apart from the few entries Wikibase
 * spells as one word, such as `"mediainfo"`.
 */
public fun Enum<*>.argumentName(): String = SPELLED_APART[this] ?: name.lowercase().replace('_', '-')

/**
 * The entry of [E] that [value], the argument called [parameter], names.
 *
 * @throws IllegalArgumentException when it names none, saying which it could have been.
 */
public inline fun <reified E : Enum<E>> enumArgument(parameter: String, value: String): E =
    enumArgument(parameter, value, enumValues<E>())

/**
 * The entry among [entries] that [value], the argument called [parameter], names, as [enumArgument] reads it.
 */
@PublishedApi
internal fun <E : Enum<E>> enumArgument(parameter: String, value: String, entries: Array<E>): E =
    entries.firstOrNull { it.argumentName() == value }
        ?: throw IllegalArgumentException(
            "$parameter cannot be '$value': it is one of ${entries.joinToString { "'${it.argumentName()}'" }}"
        )

/**
 * The entry of [E] that [value], the argument called [parameter], names, or `null` when it was not given.
 *
 * @throws IllegalArgumentException when it names none, saying which it could have been.
 */
public inline fun <reified E : Enum<E>> enumArgumentOrNull(parameter: String, value: String?): E? =
    enumArgumentOrNull(parameter, value, enumValues<E>())

/** [enumArgumentOrNull] among [entries], as [enumArgument] reads them: `null` when no [value] was given. */
@PublishedApi
internal fun <E : Enum<E>> enumArgumentOrNull(parameter: String, value: String?, entries: Array<E>): E? =
    if (value == null) null else enumArgument(parameter, value, entries)
