package com.fenakhay.kwikibot.model.user

/**
 * One entry in a wiki's block list.
 *
 * Distinct from [BlockInfo], which describes the block found *on* a known user and therefore needs no target.
 * An entry in the list has to name who or what is blocked, and that is not always an account: a block can
 * cover a single address or a whole range.
 */
public data class BlockRecord(
    /** The block itself, with its reason and expiry. */
    val info: BlockInfo,
    /** The account, address or range blocked, or `null` if the target is hidden. */
    val target: String?,
    /** Whether the wiki applied this itself, following an address used by a blocked account. */
    val isAutomatic: Boolean = false,
) {
    /** Whether the target is an address range rather than one address or an account. */
    val isRange: Boolean
        get() = target?.contains('/') == true
}
