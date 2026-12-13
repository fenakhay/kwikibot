package com.fenakhay.kwikibot.model.user

/**
 * Whether [name] is an IPv4 or IPv6 address, as the user name of an edit made logged out is: `192.0.2.7`,
 * `2001:db8::7`.
 */
public fun isIpAddress(name: String): Boolean = isIpv4(name) || isIpv6(name)

/** Whether [range] is an IPv4 or IPv6 range in CIDR notation, as a range block names one: `192.0.2.0/24`. */
public fun isIpRange(range: String): Boolean {
    val slash = range.indexOf('/')
    if (slash < 0) return false
    val address = range.substring(0, slash)
    val bits = range.substring(slash + 1).takeIf { it.isNotEmpty() && it.all(Char::isAsciiDigit) }
    val prefix = bits?.toIntOrNull() ?: return false
    return when {
        isIpv4(address) -> prefix <= IPV4_BITS
        isIpv6(address) -> prefix <= IPV6_BITS
        else -> false
    }
}

private fun isIpv4(text: String): Boolean {
    val parts = text.split('.')
    return parts.size == IPV4_PARTS &&
        parts.all { part ->
            part.length in 1..IPV4_DIGITS && part.all(Char::isAsciiDigit) && part.toInt() <= IPV4_MAX
        }
}

private fun isIpv6(text: String): Boolean {
    val halves = text.split("::")
    if (text.count { it == ':' } < 2 || halves.size > 2) return false
    val groups = halves.flatMap { half -> if (half.isEmpty()) emptyList() else half.split(':') }
    val embedded = groups.lastOrNull()?.takeIf { '.' in it }
    val hex = if (embedded != null) groups.dropLast(1) else groups
    val width = hex.size + if (embedded != null) 2 else 0
    val wellFormed =
        (embedded == null || (isIpv4(embedded) && text.endsWith(embedded))) &&
            hex.all { group -> group.length in 1..IPV6_DIGITS && group.all { it.isHexDigit() } }
    return wellFormed && if (halves.size == 2) width < IPV6_GROUPS else width == IPV6_GROUPS
}

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

private fun Char.isHexDigit(): Boolean = isAsciiDigit() || this in 'a'..'f' || this in 'A'..'F'

private const val IPV4_PARTS = 4
private const val IPV4_DIGITS = 3
private const val IPV4_MAX = 255
private const val IPV4_BITS = 32
private const val IPV6_BITS = 128
private const val IPV6_DIGITS = 4
private const val IPV6_GROUPS = 8
