import com.fenakhay.kwikibot.bot.NonInteractive as ClientNonInteractive
import com.fenakhay.kwikibot.bot.ScriptedPrompt as ClientScriptedPrompt

/**
 * A prompt with the answers written down in advance, for tests and for a run that knows what it wants. An
 * empty answer is the Enter key. Running out of answers falls back to [fallback], a `NonInteractive` unless
 * given.
 */
@JsExport
public class ScriptedPrompt(answers: Array<String>, fallback: Prompt? = null) :
    Prompt(ClientScriptedPrompt(answers.toList(), fallback?.prompt ?: ClientNonInteractive()))
