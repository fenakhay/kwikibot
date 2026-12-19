import com.fenakhay.kwikibot.bot.Prompt as ClientPrompt
import com.fenakhay.kwikibot.bot.TerminalPrompt as ClientTerminalPrompt

/**
 * A prompt that reads the terminal. If standard input reaches its end, the default is taken.
 *
 * @param output what the question is written with; standard output unless given.
 * @param input gives the next line typed, or `null` once input has ended, and may return a promise; standard
 *   input unless given, which needs Node.
 */
@JsExport
public class TerminalPrompt(
    output: ((text: String) -> Unit)? = null,
    input: (() -> Awaitable<String?>)? = null,
) : Prompt(terminalPrompt(output, input))

private fun terminalPrompt(output: ((String) -> Unit)?, input: (() -> Awaitable<String?>)?): ClientPrompt {
    val read: (suspend () -> String?)? = input?.let { { settledCall(it).unsafeCast<String?>() } }
    return when {
        output != null && read != null -> ClientTerminalPrompt({ text -> fromJs { output(text) } }, read)
        output != null -> ClientTerminalPrompt({ text -> fromJs { output(text) } })
        read != null -> ClientTerminalPrompt(input = read)
        else -> ClientTerminalPrompt()
    }
}
