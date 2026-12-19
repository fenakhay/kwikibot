import com.fenakhay.kwikibot.bot.NonInteractive as ClientNonInteractive

/**
 * A prompt with no person behind it: every question is answered with the configured default and counted, so a
 * bot can say in its report how many decisions it made on the operator's behalf. Of a list of choices, it
 * takes the first.
 */
@JsExport
public class NonInteractive(
    /** What to answer a yes-or-no question. */
    answer: Boolean = false,
    /** What to answer a request for text, or the question's default when empty. */
    textAnswer: String = "",
) : Prompt(ClientNonInteractive(answer, textAnswer)) {

    /** How many questions were answered without anybody being asked. */
    public val asked: Int
        get() = (prompt as ClientNonInteractive).asked
}
