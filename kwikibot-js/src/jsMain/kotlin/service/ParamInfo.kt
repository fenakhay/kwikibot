import com.fenakhay.kwikibot.protocol.ParamInfo as ClientParamInfo
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/**
 * What a wiki says its own API accepts, reached as `wiki.paramInfo`. Answers are kept for as long as the wiki
 * is open.
 */
@JsExport
public class ParamInfo
internal constructor(private val info: ClientParamInfo, private val scope: CoroutineScope) {

    /** How many modules one request may name. */
    public val maxModules: Int
        get() = ClientParamInfo.MAX_MODULES

    /**
     * The description of [module], named as `paraminfo` names it, such as `"query+categorymembers"`, or
     * `null` when this wiki has no such module.
     */
    public fun module(module: String): Promise<ModuleDescription?> = scope.promise {
        info.module(module)?.let(::ModuleDescription)
    }

    /**
     * The most results [module] returns in one request through [parameter], for an account with
     * `apihighlimits` when [highLimits] is `true`. `null` when it has no such limit, or the wiki did not say.
     */
    public fun limit(module: String, parameter: String, highLimits: Boolean): Promise<Int?> = scope.promise {
        info.limit(module, parameter, highLimits)
    }

    /** Whether [module] takes [parameter] on this wiki. */
    public fun supports(module: String, parameter: String): Promise<Boolean> = scope.promise {
        info.supports(module, parameter)
    }

    /**
     * The values [parameter] of [module] accepts on this wiki, or `null` when there is no such parameter, or
     * it takes free text.
     */
    public fun values(module: String, parameter: String): Promise<Array<String>?> = scope.promise {
        info.values(module, parameter)?.toTypedArray()
    }

    /** Whether this wiki has announced that [value] of [parameter] is going away. */
    public fun isDeprecated(module: String, parameter: String, value: String): Promise<Boolean> =
        scope.promise {
            info.isDeprecated(module, parameter, value)
        }

    /** Fetches each of [modules] not already known, in as few requests as it can. */
    public fun prefetch(modules: Array<String>): Promise<Unit> = scope.promiseVoid {
        info.prefetch(modules.toList())
    }

    /** Every module matching [patterns], which may use the `*` the API accepts, such as `"query+*"`. */
    public fun modules(patterns: Array<String>): Promise<Array<ModuleDescription>> = scope.promise {
        info.modules(*patterns).map(::ModuleDescription).toTypedArray()
    }
}
