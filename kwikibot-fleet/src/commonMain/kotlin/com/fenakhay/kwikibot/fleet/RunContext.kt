package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.bot.CommonOptions
import com.fenakhay.kwikibot.bot.run.ActionOutcome
import com.fenakhay.kwikibot.bot.run.PageOutcome
import com.fenakhay.kwikibot.bot.run.StopPolicy
import com.fenakhay.kwikibot.client.Family
import com.fenakhay.kwikibot.client.Wiki
import com.fenakhay.kwikibot.model.LangCode
import kotlinx.io.files.Path

/**
 * What a run has of its host, and how it talks back.
 *
 * An interface, so a host other than [Fleet] can stand behind it, and a test with [RecordingContext]. A bot
 * says what it is doing and how much there is to do, asks a person when it has to, and checks whether it may
 * go on. Handing [outcomes] to a run's `onOutcome` gives most of that free.
 */
public interface RunContext {

    /** The wiki this bot's account edits, opened once and shared with every bot on the same account. */
    public val wiki: Wiki

    /** The fleet's stop page, to pass to `botRun`. */
    public val stopPolicy: StopPolicy

    /** The common flags this run was started with. */
    public val options: CommonOptions

    /** What the common flags did not take, in order, for the bot to read itself. */
    public val arguments: List<String>

    /** Where this run may write files, or `null` where there is no filesystem. */
    public val directory: Path?

    /**
     * Another wiki, as the same account. In a run told to save, a wiki where that account may not save, as
     * one outside the bot group there, is open for reading only: a check the run's writes pass refuses a
     * write to it before it is sent, with [com.fenakhay.kwikibot.net.transport.WriteWithheld].
     */
    public suspend fun open(language: LangCode, family: Family): Wiki

    /** Says one line about what the run is doing. */
    public fun say(message: String, level: Level = Level.INFO)

    /** Says how much more work there is, so progress can be shown. Called per pass as totals become known. */
    public fun expect(items: Int)

    /**
     * Says the run stopped before doing all it set out to. The first reason given is the one kept, and it
     * makes `fleetMain` exit with 1. A fleet also says it for a run told to stop by [stopPolicy] or
     * [mayContinue], or handing [outcomes] a page it did not attempt.
     */
    public fun stopped(reason: String)

    /** Runs [work] as a named phase of this run, whose context says things under that name. */
    public suspend fun <T> step(name: String, work: suspend (RunContext) -> T): T

    /**
     * Parks this lane and asks a person, while other bots keep going.
     *
     * @return whether they said yes. Where nobody can answer, the answer is no.
     */
    public suspend fun ask(question: Question): Boolean

    /**
     * Whether the run may go on, for a bot with a loop of its own.
     *
     * Fail-closed: a stop page that cannot be read answers `false`. A cancelled run throws instead of
     * answering.
     */
    public suspend fun mayContinue(): Boolean

    /** Hand this to a run's `onOutcome`, which counts each page and keeps the heartbeat going. */
    public val outcomes: (PageOutcome) -> Unit

    /**
     * Hand this to an action run's `onOutcome`, which counts each page as [outcomes] does, an action done as
     * a page saved. A host that does not count them takes them and does nothing.
     */
    public val actionOutcomes: (ActionOutcome) -> Unit
        get() = {}

    /** How much a line matters. */
    public enum class Level {
        /** What the run is doing. */
        INFO,

        /** A page changed. */
        SAVED,

        /** A page deliberately left alone. */
        SKIPPED,

        /** Something went wrong that did not end the run. */
        ERROR,
    }
}
