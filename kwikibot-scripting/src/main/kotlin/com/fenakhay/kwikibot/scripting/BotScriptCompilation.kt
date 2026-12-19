package com.fenakhay.kwikibot.scripting

import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptAcceptedLocation
import kotlin.script.experimental.api.ScriptCollectedData
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptConfigurationRefinementContext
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
