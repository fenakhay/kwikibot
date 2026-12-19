import com.fenakhay.kwikibot.bindings.connect.userAgent
import com.fenakhay.kwikibot.bindings.fleet.fleetEndpointOf
import com.fenakhay.kwikibot.bindings.fleet.fleetWithDefaults
import com.fenakhay.kwikibot.bindings.fleet.runOptionsOf
import com.fenakhay.kwikibot.bot.CommonOptions as ClientCommonOptions
import com.fenakhay.kwikibot.client.WikiClient
import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.fleet.Accounts as ClientAccounts
import com.fenakhay.kwikibot.fleet.Bot as FleetBot
import com.fenakhay.kwikibot.fleet.Declined
import com.fenakhay.kwikibot.fleet.Fleet as ClientFleet
import com.fenakhay.kwikibot.fleet.RunContext as ClientRunContext
import com.fenakhay.kwikibot.fleet.Schedule as ClientSchedule
import com.fenakhay.kwikibot.fleet.SharedStop
import com.fenakhay.kwikibot.fleet.fleetMain as clientFleetMain
import com.fenakhay.kwikibot.net.auth.Credentials
import com.fenakhay.kwikibot.net.environmentVariable
import io.ktor.client.engine.HttpClientEngine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.js.Promise
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.promise
import kotlinx.coroutines.suspendCancellableCoroutine

/** A schedule firing every [milliseconds]. */
@JsExport
public fun every(milliseconds: Double): Schedule = Schedule(ClientSchedule.every(milliseconds.milliseconds))

/**
 * A schedule on a five-field cron expression, as [zone] tells the time, such as `"Europe/Berlin"`. A firing
 * during a run waits its turn, and firings missed while nothing was running are not made up.
 */
@JsExport
public fun cron(expression: String, zone: String = "UTC"): Schedule =
    Schedule(ClientSchedule.cron(expression, zone))

/**
 * Many bots in one process, one lane each: bots run at the same time as each other, and one at a time within
 * a bot. What goes wrong in a run stays in that run. JavaScript has one thread, so lanes take turns at each
 * `await`, and a transform that blocks holds them all.
 */
@JsExport
public class Fleet
internal constructor(
    internal val fleet: ClientFleet,
    private val accounts: ClientAccounts?,
    internal val scope: CoroutineScope,
) {

    /**
     * Queues a run of the bot called [id] in its lane.
     *
     * @param id which bot.
     * @param arguments what to hand it.
     * @param save whether it may save. A dry run unless told.
     * @return what to call the run.
     * @throws IllegalStateException if the fleet is closed, since nothing would ever run it.
     */
    public fun start(id: String, arguments: Array<String> = emptyArray(), save: Boolean = false): Double =
        startRun(id, ClientCommonOptions(save = save), arguments)

    /** Stops a run, and says whether there was such a run still to stop. */
    public fun cancel(run: Double): Boolean = fleet.cancel(run.toLong())

    /** Every run asked for, oldest first. */
    public fun runs(): Array<FleetRun> = fleet.runs.value.map(::FleetRun).toTypedArray()

    /**
     * What is happening, as it happens. A walk sees only what follows its start, and closing the fleet ends
     * it: it finishes as a loop does, rather than rejecting.
     */
    public fun events(): AsyncIterable<FleetEvent> =
        fleet.events.toAsyncIterableEndingWith(scope, ::FleetEvent)

    /** Resolves once every run asked for so far has ended, or the fleet is closed, which ends them all. */
    public fun idle(): Promise<Unit> = untilClosed { fleet.awaitIdle() }

    /** Runs each bot that has a schedule when it comes round, until the fleet is closed. */
    public fun serve(): Promise<Unit> = untilClosed { fleet.serve() }

    /** Stops every run and closes every account. */
    public fun close() {
        scope.cancel()
        accounts?.close()
    }

    /** The bots this fleet runs. */
    public val registry: BotRegistry
        get() = BotRegistry(fleet.registry.all.map { (it as SpecBot).spec }.toTypedArray())

    /**
     * Queues a run of the bot called [id] in its lane, with the common flags and the rest of its command
     * line.
     *
     * @return what to call the run.
     * @throws IllegalStateException if the fleet is closed, since nothing would ever run it.
     */
    public fun startWith(
        id: String,
        options: CommonOptions? = null,
        arguments: Array<String> = emptyArray(),
    ): Double = startRun(id, runOptionsOf(options?.options), arguments)

    private fun startRun(id: String, options: ClientCommonOptions, arguments: Array<String>): Double {
        check(scope.isActive) { "the fleet is closed, so it cannot run '$id'" }
        return fleet.start(id, options, arguments.toList()).toDouble()
    }

    /**
     * Every run, each time one changes, starting with how they are now. Closing the fleet ends a walk, as it
     * does one of `events`.
     */
    public fun watchRuns(): AsyncIterable<Array<FleetRun>> =
        fleet.runs.toAsyncIterableEndingWith(scope) { views -> views.map(::FleetRun).toTypedArray() }

    /**
     * Runs each bot that has a schedule when it comes round, with the common flags, until the fleet is
     * closed.
     */
    public fun serveWith(options: CommonOptions): Promise<Unit> = untilClosed { fleet.serve(options.options) }

    /** [work] until it ends or the fleet is closed, which is how a server ends, so not a failure. */
    @OptIn(DelicateCoroutinesApi::class)
    private fun untilClosed(work: suspend () -> Unit): Promise<Unit> = GlobalScope.promiseVoid {
        try {
            scope.async { work() }.await()
        } catch (_: CancellationException) {
            return@promiseVoid
        }
    }
}

/**
 * Opens a fleet of [bots] on one wiki. Bots on one account share one login and one budget.
 *
 * @param options the wiki, and how to reach it.
 * @param bots the bots.
 */
@JsExport
public fun createFleet(options: FleetOptions, bots: Array<BotSpec>): Promise<Fleet> =
    createFleet(options, bots, engine = null)

/** [createFleet], through [engine], or the platform's own when it is `null`. */
internal fun createFleet(
    options: FleetOptions,
    bots: Array<BotSpec>,
    engine: HttpClientEngine?,
): Promise<Fleet> {
    withoutLoggingBanner()
    val scope = CoroutineScope(SupervisorJob())
    return scope.promise {
        val endpoint = fleetEndpointOf(options.server, options.scriptPath)
        val accounts =
            ClientAccounts(
                WikiConfig(userAgent = userAgent(options.contact)),
                credentials = { account -> credentialsOf(options, account) },
                clients = { config, login -> WikiClient(config, login, engine = engine) },
            )
        val stop = options.stopPage?.let { page -> SharedStop.onPage(accounts.wiki(endpoint), page) }
        val fleet =
            fleetWithDefaults(
                bots.map(::SpecBot),
                accounts,
                endpoint,
                scope,
                questions = { bot, question ->
                    val ask = options.onAsk
                    val runId = question.runId?.toDouble() ?: Double.NaN
                    ask != null && settledCall { ask(bot, question.title, question.summary, runId) } == true
                },
                out = lineObserver(options.onLine),
                stop = stop,
            )
        Fleet(fleet, accounts, scope)
    }
}

/**
 * Starts a program of many bots from its command line, in Node: `list`, `run <bot>`, `run --all` or `serve`,
 * with `kwikibot.toml` and the common flags. Exits with the status: 0 only if every run ended clean, 1 if one
 * failed, was cancelled or declined, or stopped early, and 2 for a bad command line.
 *
 * @param args the command line, without Node's own two entries.
 * @param bots the bots.
 */
@JsExport
public fun fleetMain(args: Array<String>, bots: Array<BotSpec>) {
    withoutLoggingBanner()
    clientFleetMain(args, bots.map(::SpecBot))
}

/** `fleetMain`, with [prompt] answering a run's question in place of the terminal. */
@JsExport
public fun fleetMainWith(args: Array<String>, bots: Array<BotSpec>, prompt: Prompt) {
    withoutLoggingBanner()
    clientFleetMain(args, bots.map(::SpecBot), prompt.prompt)
}

private fun credentialsOf(options: FleetOptions, account: String?): Credentials {
    if (account == null) {
        return options.login?.credentials
            ?: hideCredentials(Credentials.fromEnvironment("KWIKIBOT", ::environmentVariable))
    }
    val table: dynamic = options.accounts
    val named: BotPassword? = if (table == null) null else table[account].unsafeCast<BotPassword?>()
    return named?.credentials
        ?: hideCredentials(ClientAccounts.namedCredentials(account, ::environmentVariable))
}

/** A bot written in JavaScript, as a fleet runs it. */
internal class SpecBot(val spec: BotSpec) : FleetBot {
    override val id: String
        get() = spec.id

    override val description: String
        get() = spec.description.orEmpty()

    override val account: String?
        get() = spec.account

    override val schedule: ClientSchedule?
        get() = spec.schedule?.schedule

    @Suppress("ThrowsCount", "SwallowedException")
    override suspend fun run(context: ClientRunContext) {
        val job = currentCoroutineContext()[Job]
        job?.ensureActive()
        val calls = SupervisorJob(job)
        val scope = CoroutineScope(currentCoroutineContext() + calls)
        val abort = RunAbort(scope)
        try {
            settledCall { spec.run(RunContext(context, scope, abort.signal)) }
            job?.ensureActive()
        } catch (e: DeclinedError) {
            throw Declined(e.message ?: "declined")
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            throw BotFailure(failure.message ?: failure.toString())
        } finally {
            abort.dispose()
            calls.complete()
        }
    }
}

/**
 * The signal of one run, aborted as soon as [scope] is cancelled. It waits as a child of the scope because a
 * cancellation handler runs at the moment of cancelling, where a job's completion would come only after the
 * run had already given up on its bot, which is too late to say anything to it.
 */
private class RunAbort(scope: CoroutineScope) {
    private val controller: dynamic = js("new AbortController()")
    private var over = false

    val signal: AbortSignal = controller.signal.unsafeCast<AbortSignal>()

    private val waiting =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            suspendCancellableCoroutine<Unit> { cancelled ->
                cancelled.invokeOnCancellation { if (!over) abort() }
            }
        }

    private fun abort() {
        controller.abort(js("new DOMException('the run was cancelled', 'AbortError')"))
    }

    /** The run is over, and whatever cancels its scope from here on says nothing to anyone. */
    fun dispose() {
        over = true
        waiting.cancel()
    }
}

/** [onLine] as a fleet's output, which takes each line whatever the callback does with it. */
internal fun lineObserver(onLine: ((line: String) -> Unit)?): (String) -> Unit {
    val report = ObserverReport("onLine")
    return { line -> report.observing { onLine?.invoke(line).unsafeCast<Any?>() } }
}

/**
 * What a bot threw, as an exception: a JavaScript `Error` is not one, and a lane only keeps exceptions to
 * itself.
 */
private class BotFailure(message: String) : Exception(message)
