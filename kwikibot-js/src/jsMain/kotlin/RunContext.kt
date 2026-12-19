import com.fenakhay.kwikibot.bindings.common.enumArgument
import com.fenakhay.kwikibot.client.Family as ClientFamily
import com.fenakhay.kwikibot.fleet.Question as ClientQuestion
import com.fenakhay.kwikibot.fleet.RunContext as ClientRunContext
import com.fenakhay.kwikibot.model.LangCode
import kotlin.js.Promise
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise

/** What a run has of its fleet, and how it talks back. */
@JsExport
public class RunContext
internal constructor(
    private val context: ClientRunContext,
    private val scope: CoroutineScope,
    /**
     * Aborted the moment the run is cancelled or its fleet closed, for handing to `fetch` and the like, with
     * an `AbortError` as its `reason`. The run does not wait for a bot that ignores it: it ends `"cancelled"`
     * at once and its lane takes the next run, since a promise may never settle, while what the bot is still
     * doing goes on beside that, and every call it makes on this context rejects.
     */
    public val signal: AbortSignal,
) {

    /**
     * The wiki this bot's account edits, shared with every bot on the account. It is the fleet's to close, so
     * its `close` does nothing.
     */
    public val wiki: Wiki = Wiki(context.wiki, scope, null)

    /** What the run was started with, after the flags. */
    public val arguments: Array<String>
        get() = context.arguments.toTypedArray()

    /** Whether the run was told to save. */
    public val save: Boolean
        get() = context.options.save

    /** Where this run may write files, or `null` where there is no filesystem. */
    public val directory: String?
        get() = context.directory?.toString()

    /**
     * Another wiki, as the same account, by language and family name, such as `"en"`, `"wiktionary"`. Its
     * session is shared and the fleet's to close, so its `close` does nothing, and the run goes on.
     */
    public fun open(language: String, family: String): Promise<Wiki> = scope.promise {
        val named = requireNotNull(ClientFamily.named(family)) { "there is no family called '$family'" }
        Wiki(context.open(LangCode(language), named), scope, null)
    }

    /** Says one line about what the run is doing. */
    public fun say(message: String) {
        context.say(message)
    }

    /** Says how much more work there is. */
    public fun expect(items: Int) {
        context.expect(items)
    }

    /** Says the run stopped before doing all it set out to. The first reason given is the one kept. */
    public fun stopped(reason: String) {
        context.stopped(reason)
    }

    /** Runs [work] as a named phase of this run. */
    public fun <T> step(name: String, work: (context: RunContext) -> Awaitable<T>): Promise<T> =
        scope.promise {
            context.step(name) { inner -> settled { work(RunContext(inner, scope, signal)) } }
        }

    /** Parks this lane and asks a person, while other bots keep going. */
    public fun ask(title: String, summary: String = ""): Promise<Boolean> = scope.promise {
        context.ask(ClientQuestion(title, summary))
    }

    /** Parks this lane and asks a person [question], which can show a diff, while other bots keep going. */
    public fun askQuestion(question: Question): Promise<Boolean> = scope.promise {
        context.ask(ClientQuestion(question.title, question.summary.orEmpty(), question.diff))
    }

    /**
     * Says one line about what the run is doing, with how much it matters: `"info"`, `"saved"`, `"skipped"`
     * or `"error"`.
     */
    public fun sayAt(message: String, level: RunLevel) {
        context.say(message, enumArgument<ClientRunContext.Level>("level", level.unsafeCast<String>()))
    }

    /** The fleet's stop page, to give a run as its `stopPolicy`. */
    public val stopPolicy: StopPolicy
        get() = StopPolicy(context.stopPolicy)

    /** The common flags this run was started with. */
    public val options: CommonOptions
        get() = CommonOptions(context.options)

    /** Hand this to a run's `onOutcome`, which counts each page and keeps the heartbeat going. */
    public val outcomes: (outcome: PageOutcome) -> Unit
        get() = { context.outcomes(it.outcome) }

    /**
     * Another wiki, as the same account, in [language] of [family], which may be one of your own. As with
     * `open`, its `close` does nothing, since the session is the fleet's.
     */
    public fun openFamily(language: String, family: Family): Promise<Wiki> = scope.promise {
        Wiki(context.open(LangCode(language), family.family), scope, null)
    }

    /** Whether the run may go on. A stop page that cannot be read answers `false`. */
    public fun mayContinue(): Promise<Boolean> = scope.promise { context.mayContinue() }

    /**
     * Runs over [titles], as `Wiki.run` does, under this fleet's stop page and counted against this run.
     *
     * @param titles the pages.
     * @param summary the edit summary.
     * @param transform takes a page's text and title, and returns its new text, or `null` to leave it alone.
     * @param maxEdits how many edits to save at most.
     */
    public fun run(
        titles: Array<String>,
        summary: String,
        transform: (text: String, title: String) -> Awaitable<String?>,
        maxEdits: Int? = null,
    ): Promise<RunReport> = scope.promise {
        runBot(
            context.wiki,
            titles,
            summary,
            transform,
            context.options.save,
            onChange = null,
            stopPolicy = context.stopPolicy,
            maxEdits = maxEdits,
            onOutcome = context.outcomes,
        )
    }
}
