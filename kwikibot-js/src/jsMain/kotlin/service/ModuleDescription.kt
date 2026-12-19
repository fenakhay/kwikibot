import com.fenakhay.kwikibot.protocol.ModuleDescription as ClientModuleDescription

/** One API module, as the wiki describes it. */
@JsExport
public class ModuleDescription internal constructor(private val module: ClientModuleDescription) {

    /** Its own name, such as `"usercontribs"`. */
    public val name: String
        get() = module.name

    /** Its full path, such as `"query+usercontribs"`, which is how it is asked for. */
    public val path: String
        get() = module.path

    /** Its parameters, by name. */
    public val parameters: Record<String, ParamDescription>
        get() = module.parameters.toRecord(::ParamDescription)

    /** Whether it changes the wiki. */
    public val isWrite: Boolean
        get() = module.isWrite

    /** Whether it must be POSTed. */
    public val mustBePosted: Boolean
        get() = module.mustBePosted

    /** What provides it: `"MediaWiki"` for core, otherwise the extension's name. */
    public val source: String?
        get() = module.source

    /** The extension's display name, which differs from [source] for some extensions. */
    public val sourceName: String?
        get() = module.sourceName

    /**
     * Which of its parent's groups it is in, as the wiki says it: `"action"`, `"format"`, for a submodule of
     * `query` `"list"`, `"prop"` or `"meta"`, or what an extension calls its own, such as `"submodule"`.
     */
    public val group: ModuleGroup?
        get() = module.group.unsafeCast<ModuleGroup?>()

    /** The prefix its own parameters carry, such as `"uc"`. */
    public val prefix: String
        get() = module.prefix

    /** Whether the wiki has announced it is going away. */
    public val deprecated: Boolean
        get() = module.deprecated

    /** Whether it is for MediaWiki's own use, with no compatibility promise. */
    public val internal: Boolean
        get() = module.internal

    /** Whether it takes a parameter called [parameter] on this wiki. */
    public fun has(parameter: String): Boolean = parameter in module

    /** The parameter called [parameter], or `null` when this wiki's version of it has none. */
    public fun get(parameter: String): ParamDescription? = module[parameter]?.let(::ParamDescription)
}
