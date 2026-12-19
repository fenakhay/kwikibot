package com.fenakhay.kwikibot.protocol

import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.array
import com.fenakhay.kwikibot.protocol.decode.flag
import com.fenakhay.kwikibot.protocol.decode.int
import com.fenakhay.kwikibot.protocol.decode.obj
import com.fenakhay.kwikibot.protocol.decode.objects
import com.fenakhay.kwikibot.protocol.decode.string
import com.fenakhay.kwikibot.protocol.decode.strings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/**
 * What a wiki says its own API accepts.
 *
 * Two things make this worth asking rather than assuming. A limit is not a constant: the same query returns
 * 50 results for one account and 500 for another, and hard-coding either wastes requests or gets them
 * refused. And a parameter is not permanent: MediaWiki adds and removes them between versions, so a bot that
 * must run against an old third-party wiki has to ask before it sends.
 *
 * Answers are cached for the life of the object, since they change only when the wiki is upgraded, and
 * concurrent callers asking for the same module produce one request.
 */
public class ParamInfo(private val transport: MediaWikiTransport) {

    private val mutex = Mutex()
    private val cached = mutableMapOf<String, ModuleDescription?>()

    /**
     * The description of [module], or `null` if this wiki has no such module.
     *
     * Modules are named as `paraminfo` names them: `query+categorymembers`, `edit`, `upload`.
     */
    public suspend fun module(module: String): ModuleDescription? {
        if (module in cached) return cached[module]

        return mutex.withLock {
            if (module in cached) return@withLock cached[module]
            fetch(module).also { cached[module] = it }
        }
    }

    /**
     * The most results [module] will return in one request for this account.
     *
     * `null` when the module has no such limit, or the wiki did not say. A caller that gets `null` should
     * send `max` and let the wiki decide, which is what it is for.
     */
    public suspend fun limit(module: String, parameter: String, highLimits: Boolean): Int? {
        val described = module(module)?.get(parameter) ?: return null
        return if (highLimits) described.highLimit ?: described.limit else described.limit
    }

    /** Whether [module] takes [parameter] on this wiki. */
    public suspend fun supports(module: String, parameter: String): Boolean =
        module(module)?.contains(parameter) == true

    /**
     * The values [parameter] of [module] accepts on this wiki.
     *
     * `null` when the wiki has no such module or parameter, or the parameter takes free text: there is then
     * no list to check a value against. [parameter] is named without the module's prefix, as `paraminfo`
     * names it.
     */
    public suspend fun values(module: String, parameter: String): List<String>? =
        module(module)?.get(parameter)?.let { described -> described.values.takeIf { it.isNotEmpty() } }

    /**
     * Whether this wiki has announced that [value] of [parameter] is going away.
     *
     * A deprecated value still works, but every response to a request that sends it carries a warning. A
     * caller that knows the replacement can ask first and send that instead.
     */
    public suspend fun isDeprecated(module: String, parameter: String, value: String): Boolean =
        module(module)?.get(parameter)?.let { value in it.deprecatedValues } == true

    /**
     * Fetches each of [modules] not already known, [MAX_MODULES] to a request.
     *
     * For a caller about to ask about several modules, which would otherwise cost a request each. A module
     * the wiki lacks is remembered as absent, so a later [module] call for it sends no request.
     */
    public suspend fun prefetch(modules: Collection<String>) {
        val wanted = mutex.withLock { modules.distinct().filterNot { it in cached } }

        for (batch in wanted.chunked(MAX_MODULES)) {
            val described = modules(*batch.toTypedArray()).mapTo(mutableSetOf()) { it.path }
            mutex.withLock {
                batch.filterNot { it in described || it in cached }.forEach { cached[it] = null }
            }
        }
    }

    /**
     * Every module matching [patterns], which may use the `*` the API accepts.
     *
     * `modules("*", "query+*")` describes a wiki's whole API surface in one request. Results join the cache,
     * so a later [module] call for any of them costs nothing.
     */
    public suspend fun modules(vararg patterns: String): List<ModuleDescription> {
        val described =
            request(patterns.joinToString("|"))
                .filterNot { it.containsKey("missing") }
                .map { it.toModule(it.string("path").orEmpty()) }

        mutex.withLock {
            described.forEach { cached[it.path] = it }
        }
        return described
    }

    /**
     * The description of [module], or `null` if the wiki does not have it. A module the wiki does not have
     * comes back flagged rather than omitted.
     */
    private suspend fun fetch(module: String): ModuleDescription? {
        val described = request(module).firstOrNull() ?: return null

        if (described.containsKey("missing")) return null

        return described.toModule(module)
    }

    /**
     * The raw module descriptions for a `modules` value.
     *
     * `helpformat=none` drops the prose, which is most of the payload and none of what this reads.
     */
    private suspend fun request(modules: String): List<JsonObject> {
        val response =
            transport
                .call(ApiRequest.of("paraminfo", "modules" to modules, "helpformat" to "none"))
                .throwOnError()

        return response.obj("paraminfo")?.array("modules").objects()
    }

    private fun JsonObject.toModule(fallback: String) =
        ModuleDescription(
            name = string("name") ?: fallback,
            path = string("path") ?: fallback,
            parameters =
                array("parameters").objects().associate { parameter ->
                    val name = parameter.string("name").orEmpty()
                    name to parameter.toDescription(name)
                },
            isWrite = flag("writerights") || flag("mustbeposted"),
            mustBePosted = flag("mustbeposted"),
            source = string("source"),
            sourceName = string("sourcename"),
            group = string("group"),
            prefix = string("prefix").orEmpty(),
            deprecated = flag("deprecated"),
            internal = flag("internal"),
        )

    /**
     * The parameter called [name] this object describes.
     *
     * Its `type` is a string for a simple type and a list when the parameter takes a fixed set. Its `limit`
     * and `highlimit` count the values a multi-valued parameter takes, not the results a query returns; a
     * `type=limit` parameter reports those as `max` and `highmax`.
     */
    private fun JsonObject.toDescription(name: String) =
        ParamDescription(
            name = name,
            type = string("type"),
            values = array("type").strings(),
            limit = int("max"),
            highLimit = int("highmax"),
            required = flag("required"),
            multiValued = flag("multi"),
            default = string("default"),
            deprecated = flag("deprecated"),
            deprecatedValues = array("deprecatedvalues").strings(),
            sensitive = flag("sensitive"),
            valueLimit = int("limit"),
            highValueLimit = int("highlimit"),
            internalValues = array("internalvalues").strings(),
        )

    /** How many modules one request may name. */
    public companion object {
        /** What `modules` takes from an account without `apihighlimits`, which is safe for any account. */
        public const val MAX_MODULES: Int = 50
    }
}
