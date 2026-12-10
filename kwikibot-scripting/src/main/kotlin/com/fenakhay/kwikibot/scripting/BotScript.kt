package com.fenakhay.kwikibot.scripting

import com.fenakhay.kwikibot.bot.BotStart
import com.fenakhay.kwikibot.bot.botMain
import com.fenakhay.kwikibot.net.displayable
import kotlin.script.experimental.annotations.KotlinScript
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptAcceptedLocation
import kotlin.script.experimental.api.ScriptCollectedData
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptConfigurationRefinementContext
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.acceptedLocations
import kotlin.script.experimental.api.asSuccess
import kotlin.script.experimental.api.collectedAnnotations
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.dependencies
import kotlin.script.experimental.api.ide
import kotlin.script.experimental.api.onSuccess
import kotlin.script.experimental.api.refineConfiguration
import kotlin.script.experimental.api.with
import kotlin.script.experimental.dependencies.CompoundDependenciesResolver
import kotlin.script.experimental.dependencies.DependsOn
import kotlin.script.experimental.dependencies.FileSystemDependenciesResolver
import kotlin.script.experimental.dependencies.Repository
import kotlin.script.experimental.dependencies.maven.MavenDependenciesResolver
import kotlin.script.experimental.dependencies.resolveFromScriptSourceAnnotations
import kotlin.script.experimental.jvm.JvmDependency
import kotlin.script.experimental.jvm.dependenciesFromClassContext
import kotlin.script.experimental.jvm.jvm
import kotlinx.coroutines.runBlocking

/**
 * A bot written as a script, `*.bot.kts`, run with `kwikibot run`.
 *
 * Everything a bot usually needs is already imported: the run builder, page sources, fixes, the wikitext API,
 * the client and the model, and `kotlinx.coroutines.flow`. More can come from Maven with `@file:DependsOn`,
 * and from another repository named with `@file:Repository`.
 *
 * ```
 * bot {
 *     val report =
 *         wiki.botRun(options.stopPolicy(wiki)) {
 *             options.applyTo(this, wiki)
 *             source(flowOf(wiki.ref("Sandbox")))
 *             transform { page -> Edit(page.text + "\nHello.", "Saying hello") }
 *         }
 *     println(report)
 *     0
 * }
 * ```
 *
 * @param args what followed the script on the command line: the common bot flags and the script's own.
 */
@KotlinScript(
    displayName = "kwikibot bot",
    fileExtension = "bot.kts",
    compilationConfiguration = BotScriptCompilation::class,
    evaluationConfiguration = BotScriptEvaluation::class,
)
public abstract class BotScript(public val args: Array<String>) {

    /**
     * Starts the bot as `botMain` does: reads the common flags and `kwikibot.toml`, logs in, checks the
     * account, runs [block] with the wiki, and exits with the status it returns.
     *
     * A [ScriptUsage] the block throws, from [ScriptArguments], is printed with the script's usage and exits
     * with 2. Its control characters are escaped, since what it names can come from a configuration file.
     *
     * @param anonymous whether the bot may run without logging in, as long as it does not save.
     * @param block the bot, given the wiki, the options and the arguments left over, returning the status to
     *   exit with.
     */
    public fun bot(anonymous: Boolean = false, block: suspend BotStart.() -> Int): Unit =
        botMain(args, anonymous) {
            try {
                block()
            } catch (e: ScriptUsage) {
                System.err.println(
                    displayable("${e.message}\nusage: kwikibot run ${e.usage}", multiline = true)
                )
                USAGE_STATUS
            }
        }
}

/** How a bot script is compiled: what it imports, what it sees, and where `@file:DependsOn` looks. */
public object BotScriptCompilation :
    ScriptCompilationConfiguration({
        defaultImports(DependsOn::class, Repository::class)
        defaultImports(*IMPORTS.toTypedArray())
        jvm { dependenciesFromClassContext(BotScript::class, wholeClasspath = true) }
        refineConfiguration {
            onAnnotations(DependsOn::class, Repository::class, handler = ::resolveAnnotations)
        }
        ide { acceptedLocations(ScriptAcceptedLocation.Everywhere) }
    }) {
    private fun readResolve(): Any = BotScriptCompilation
}

/** How a bot script is run: with nothing beyond its arguments. */
public object BotScriptEvaluation : ScriptEvaluationConfiguration() {
    private fun readResolve(): Any = BotScriptEvaluation
}

/** The packages every bot script imports. */
internal val IMPORTS: List<String> =
    listOf(
        "com.fenakhay.kwikibot.bot.*",
        "com.fenakhay.kwikibot.bot.fix.*",
        "com.fenakhay.kwikibot.bot.run.*",
        "com.fenakhay.kwikibot.bot.source.*",
        "com.fenakhay.kwikibot.client.*",
        "com.fenakhay.kwikibot.client.model.*",
        "com.fenakhay.kwikibot.model.*",
        "com.fenakhay.kwikibot.model.page.*",
        "com.fenakhay.kwikibot.model.title.*",
        "com.fenakhay.kwikibot.wikitext.*",
        "com.fenakhay.kwikibot.wikitext.node.*",
        "com.fenakhay.kwikibot.wikitext.ops.*",
        "com.fenakhay.kwikibot.scripting.*",
        "com.fenakhay.kwikibot.wiktionary.*",
        "com.fenakhay.polyglossa.*",
        "kotlinx.coroutines.flow.*",
    )

private const val USAGE_STATUS = 2

private val resolver =
    CompoundDependenciesResolver(FileSystemDependenciesResolver(), MavenDependenciesResolver())

/** The script's configuration with what its `@file:DependsOn` and `@file:Repository` name added to it. */
private fun resolveAnnotations(
    context: ScriptConfigurationRefinementContext
): ResultWithDiagnostics<ScriptCompilationConfiguration> {
    val annotations =
        context.collectedData?.get(ScriptCollectedData.collectedAnnotations)?.takeIf { it.isNotEmpty() }
            ?: return context.compilationConfiguration.asSuccess()
    return runBlocking { resolver.resolveFromScriptSourceAnnotations(annotations) }
        .onSuccess { files ->
            context.compilationConfiguration.with { dependencies.append(JvmDependency(files)) }.asSuccess()
        }
}
