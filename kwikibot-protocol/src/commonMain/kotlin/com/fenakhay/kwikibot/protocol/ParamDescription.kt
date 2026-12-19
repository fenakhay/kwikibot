package com.fenakhay.kwikibot.protocol

/** One parameter of an API module, as the wiki describes it. */
public data class ParamDescription(
    /** The parameter's name without the module's prefix, as `paraminfo` reports it. */
    val name: String,
    /** Its type, `string` or `timestamp`, absent when it takes a fixed set instead. */
    val type: String? = null,
    /** The values it accepts, when it accepts a fixed set. */
    val values: List<String> = emptyList(),
    /**
     * For a parameter that takes a count, the largest it accepts: `max` in `paraminfo`.
     *
     * For a `type=limit` parameter this is the most results a request returns to an account without
     * `apihighlimits`.
     */
    val limit: Int? = null,
    /** The most an account with `apihighlimits` may ask for, `highmax` in `paraminfo`. */
    val highLimit: Int? = null,
    /** Whether the module refuses the request without it. */
    val required: Boolean = false,
    /** Whether it accepts several values joined by a pipe. */
    val multiValued: Boolean = false,
    /** What the wiki uses when the parameter is not sent. */
    val default: String? = null,
    /** Whether the wiki has announced this parameter is going away. */
    val deprecated: Boolean = false,
    /** Values still accepted but announced as going away, for a parameter taking a fixed set. */
    val deprecatedValues: List<String> = emptyList(),
    /** Whether the value is a credential, and so must never reach a URL or a log. */
    val sensitive: Boolean = false,
    /**
     * For a multi-valued parameter, the most values this account may join in one request.
     *
     * Not a result count: `titles` taking fifty titles at once is this, and `cmlimit` returning five hundred
     * members is [limit]. `paraminfo` calls this one `limit`, which makes the two easy to confuse.
     */
    val valueLimit: Int? = null,
    /** For a multi-valued parameter, the most values an account with `apihighlimits` may join. */
    val highValueLimit: Int? = null,
    /** Values accepted but marked internal or unstable, which may change without notice. */
    val internalValues: List<String> = emptyList(),
)
