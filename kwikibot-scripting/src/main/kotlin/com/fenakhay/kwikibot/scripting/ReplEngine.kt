package com.fenakhay.kwikibot.scripting

import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.api.ScriptEvaluationConfiguration
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.implicitReceivers
import kotlin.script.experimental.api.repl
import kotlin.script.experimental.api.valueOrThrow
import kotlin.script.experimental.api.with
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.K2ReplEvaluator
import kotlin.script.experimental.jvm.dependenciesFromClassContext
import kotlin.script.experimental.jvm.jvm
import kotlinx.coroutines.runBlocking
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.K2ReplCompiler
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.currentSnippetNo
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.disposeOnFinalization
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.withMessageCollectorAndDisposable

/**
 * Compiles and runs one line after another, each seeing what the lines before it declared.
 *
 * The only place that touches the compiler's REPL, which Kotlin does not publish as a stable API, so a change
 * to it between Kotlin versions is met here alone.
 *
 * @param receiver what every line runs against, its members in scope without a name.
 * @param imports the packages every line imports.
 */
internal class ReplEngine(private val receiver: Any, imports: List<String>) : AutoCloseable {

    private val compilation = ScriptCompilationConfiguration {
        defaultImports(*imports.toTypedArray())
        implicitReceivers(receiver::class)
        jvm { dependenciesFromClassContext(ReplEngine::class, wholeClasspath = true) }
    }

    private val evaluation = ScriptEvaluationConfiguration { implicitReceivers(receiver) }

    private val disposal: AutoCloseable
    private val compiler: K2ReplCompiler
    private val evaluator = K2ReplEvaluator()
    private var next = 0

    init {
        var closer: AutoCloseable? = null
        compiler =
            withMessageCollectorAndDisposable(disposeOnSuccess = false) { messages, disposable ->
                    closer = disposeOnFinalization(disposable)
                    ResultWithDiagnostics.Success(
                        K2ReplCompiler(
                            K2ReplCompiler.createCompilationState(messages, disposable, compilation)
                        )
                    )
                }
                .valueOrThrow()
        disposal = checkNotNull(closer)
    }

    /** What [code] came to: its value, nothing, or what went wrong, with the compiler's diagnostics. */
    fun eval(code: String): Outcome {
        val number = next++
        val source = code.toScriptSource("line$number.repl.kts")
        val compiled = runBlocking {
            compiler.compile(listOf(source), compilation.with { repl { currentSnippetNo(number) } })
        }
        val snippet =
            when (compiled) {
                is ResultWithDiagnostics.Failure -> return Outcome.NotCompiled(compiled.reports)
                is ResultWithDiagnostics.Success -> compiled.value
            }
        val evaluated =
            when (val result = runBlocking { evaluator.eval(snippet, evaluation) }) {
                is ResultWithDiagnostics.Failure -> return Outcome.NotCompiled(result.reports)
                is ResultWithDiagnostics.Success -> result.value.get().result
            }
        return when (evaluated) {
            is ResultValue.Value -> Outcome.Value(evaluated.name, evaluated.type, evaluated.value)
            is ResultValue.Unit -> Outcome.Nothing
            is ResultValue.Error -> Outcome.Threw(evaluated.error)
            is ResultValue.NotEvaluated -> Outcome.Nothing
        }
    }

    override fun close() {
        disposal.close()
    }

    /** What one line came to. */
    sealed interface Outcome {
        /** A value, kept as [name] for later lines. */
        data class Value(val name: String, val type: String, val value: Any?) : Outcome

        /** A line that has no value, such as a declaration. */
        data object Nothing : Outcome

        /** A line that did not compile, with why. */
        data class NotCompiled(val reports: List<ScriptDiagnostic>) : Outcome

        /** A line that threw [error]. */
        data class Threw(val error: Throwable) : Outcome
    }
}
