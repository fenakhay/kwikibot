import com.fenakhay.kwikibot.bot.Choice as ClientChoice
import com.fenakhay.kwikibot.bot.Prompt as ClientPrompt
import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise

/**
 * Asking a person something, and what to do when no person is present. `TerminalPrompt` reads the terminal,
 * `NonInteractive` answers with a configured default, `ScriptedPrompt` has the answers written down, and
 * `promptFrom` makes one of your own.
 */
@JsExport
@OptIn(DelicateCoroutinesApi::class)
public open class Prompt internal constructor(internal val prompt: ClientPrompt) {

    /** Whether there is a person to ask. */
    public val isInteractive: Boolean
        get() = prompt.isInteractive

    /** Asks a yes-or-no question, whose answer is [fallback] when a person gives none. */
    public fun confirm(question: String, fallback: Boolean = false): Promise<Boolean> = GlobalScope.promise {
        prompt.confirm(question, fallback)
    }

    /** Asks for one of [choices], and answers with its value. */
    public fun choose(question: String, choices: Array<Choice>): Promise<String> = GlobalScope.promise {
        prompt.choose(question, choices.map(::choiceOf))
    }

    /** Asks for a line of text, whose answer is [fallback] when a person gives none. */
    public fun text(question: String, fallback: String = ""): Promise<String> = GlobalScope.promise {
        prompt.text(question, fallback)
    }
}

/** A prompt that asks through [handlers]. */
@JsExport public fun promptFrom(handlers: PromptHandlers): Prompt = Prompt(HandledPrompt(handlers))

private class HandledPrompt(private val handlers: PromptHandlers) : ClientPrompt {
    override val isInteractive: Boolean
        get() = handlers.isInteractive ?: true

    override suspend fun confirm(question: String, default: Boolean): Boolean =
        settledCall { handlers.confirm(question, default) } == true

    override suspend fun choose(question: String, choices: List<ClientChoice<String>>): String = settledCall {
        handlers.choose(question, choices.map(::plainChoice).toTypedArray())
    }
        .unsafeCast<String>()

    override suspend fun text(question: String, default: String): String = settledCall {
        handlers.text(question, default)
    }
        .unsafeCast<String>()
}

private fun choiceOf(choice: Choice): ClientChoice<String> {
    require(choice.key.length == 1) { "a choice's key is one character, not '${choice.key}'" }
    return ClientChoice(choice.key.single(), choice.label, choice.value)
}

private fun plainChoice(choice: ClientChoice<String>): Choice {
    val plain: dynamic = js("({})")
    plain.key = choice.key.toString()
    plain.label = choice.label
    plain.value = choice.value
    return plain.unsafeCast<Choice>()
}
