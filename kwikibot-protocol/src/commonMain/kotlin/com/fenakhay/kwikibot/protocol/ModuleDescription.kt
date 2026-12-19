package com.fenakhay.kwikibot.protocol

/** One API module, as the wiki describes it. */
public data class ModuleDescription(
    /** The module's own name, `usercontribs`. */
    val name: String,
    /** Its full path, `query+usercontribs`, which is how it is asked for. */
    val path: String,
    /** Its parameters, keyed by name. */
    val parameters: Map<String, ParamDescription>,
    /** Whether the module changes the wiki, which decides how it must be paced. */
    val isWrite: Boolean = false,
    /** Whether the module must be POSTed. */
    val mustBePosted: Boolean = false,
    /**
     * What provides the module: `MediaWiki` for core, otherwise the extension's name.
     *
     * The answer to "does this wiki have Thanks", without a separate `siteinfo` round trip.
     */
    val source: String? = null,
    /** The extension's display name, which differs from [source] for some extensions. */
    val sourceName: String? = null,
    /** For a submodule of `query`, which of `list`, `prop` or `meta` it belongs to. */
    val group: String? = null,
    /** The prefix the module's own parameters carry, `uc` for `query+usercontribs`. */
    val prefix: String = "",
    /** Whether the wiki has announced this module is going away. */
    val deprecated: Boolean = false,
    /** Whether the module is for MediaWiki's own use and carries no compatibility promise. */
    val internal: Boolean = false,
) {
    /** Whether this module takes a parameter of this name on this wiki. */
    public operator fun contains(parameter: String): Boolean = parameter in parameters

    /** One parameter, or `null` if this wiki's version of the module has none by that name. */
    public operator fun get(parameter: String): ParamDescription? = parameters[parameter]
}
