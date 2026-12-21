package com.fenakhay.kwikibot.cli

import com.fenakhay.kwikibot.client.model.dump.CachedDump
import com.fenakhay.kwikibot.client.model.dump.DumpCache
import com.fenakhay.kwikibot.client.model.dump.DumpProgress
import com.fenakhay.kwikibot.client.model.dump.DumpSet
import com.fenakhay.kwikibot.client.model.dump.WikimediaDumps
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.displayable
import com.fenakhay.kwikibot.net.transport.HttpSettings
import com.fenakhay.kwikibot.net.transport.WikiHttpClient
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.terminal
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.convert
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.restrictTo
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path

/** The commands for Wikimedia's dumps: finding, downloading, listing, checking and pruning them. */
internal class Dump : SuspendingCliktCommand(name = "dump") {
    override fun help(context: Context): String = "Download Wikimedia's dumps and keep them on disk."

    override fun helpEpilog(context: Context): String =
        "Dumps are kept in \$${DumpCache.CACHE_VARIABLE}, or in kwikibot/dumps in the user's cache " +
            "directory. On Toolforge, /public/dumps is read where it is and nothing there is downloaded."

    override suspend fun run(): Unit = Unit
}

/** What every dump command reads: where the cache is. */
internal abstract class DumpCommand(name: String, protected val environment: CliEnvironment) :
    SuspendingCliktCommand(name = name) {

    /** The cache, or a refusal saying how to have one. */
    protected fun cache(): DumpCache =
        environment.dumpCache() ?: throw CliktError("nowhere to keep dumps: set ${DumpCache.CACHE_VARIABLE}")

    /** The set `--set` names, `current` unless it names another. */
    protected fun DumpCommand.setOption() =
        option("--set", help = "current (the default), history, articles or multistream.")
            .convert {
                requireNotNull(DumpSet.of(it)) { "expected current, history, articles or multistream" }
            }
            .default(DumpSet.Export.CURRENT)

    /** The day `--date` names, as `2026-11-01` or `20261101`. */
    protected fun DumpCommand.dateOption() =
        option("--date", help = "The release's date, 2026-11-01. The newest when left out.").convert {
            dateOf(it)
        }

    /** The dumps of [wiki] of [set] in the cache, made on [date] when it is given. */
    protected fun cached(wiki: String?, set: DumpSet?, date: LocalDate?): List<CachedDump> {
        val cache = cache()
        val listed =
            cache.list().filter {
                (wiki == null || it.wiki == wiki) &&
                    (set == null || it.set == set) &&
                    (date == null || it.date == date)
            }
        return listed.ifEmpty {
            listOfNotNull(wiki?.let { cache.find(it, set ?: DumpSet.Export.CURRENT, date) })
        }
    }
}

/** A dump command that asks Wikimedia's dump server, and so has to say who is asking. */
internal abstract class RemoteDumpCommand(name: String, environment: CliEnvironment) :
    DumpCommand(name, environment) {

    private val contact: String? by
        option("--contact", help = "A URL or address Wikimedia can reach you at. Required by policy.")

    private val configPath: Path? by
        option("--config", help = "Configuration file, for its contact.").convert { Path(it) }

    /** Wikimedia's dump server, reached on [connections] connections through a client of its own. */
    protected fun dumps(
        connections: Int = WikimediaDumps.DEFAULT_CONNECTIONS,
        mirror: String? = null,
    ): WikimediaDumps {
        val agent = agent()
        val client =
            WikiHttpClient.create(
                HttpSettings(maxConcurrentRequests = connections),
                engine = environment.engine,
            )
        return WikimediaDumps(client, agent, mirror = mirror, connections = connections)
    }

    /** Who to say is asking: the `--contact` given, or else the one the configuration names. */
    private fun agent(): UserAgent {
        val given = contact
        if (given != null) return userAgent(given)
        val path =
            configPath
                ?: environment.configFile()
                ?: throw CliktError(
                    "no --contact given and no configuration found; Wikimedia requires a contact"
                )
        return readConfiguration(path).toWikiConfig().userAgent
    }
}

/** `kwikibot dump dates`: the dates a wiki has a dump for, and which are finished. */
internal class DumpDates(environment: CliEnvironment) : RemoteDumpCommand("dates", environment) {
    override fun help(context: Context): String =
        "List the dates a wiki has a dump for, and which are finished."

    private val wiki: String by argument(help = "The wiki's database name, such as enwiktionary.")

    private val set: DumpSet by setOption()

    override suspend fun run() {
        val dumps = dumps()
        val dates = failingClearly { dumps.dates(wiki, set) }
        if (dates.isEmpty()) throw CliktError("Wikimedia has no ${set.id} dump of $wiki")
        for (date in dates) {
            val release = failingClearly { dumps.release(wiki, date, set) }
            val state = release?.let { "finished, ${sizeOf(it.size)} in ${it.files.size} files" }
            echo("$date  ${state ?: "not finished"}")
        }
    }
}

/** `kwikibot dump get`: downloads a release into the cache, or finds it there. */
internal class DumpGet(environment: CliEnvironment) : RemoteDumpCommand("get", environment) {
    override fun help(context: Context): String =
        "Download a wiki's dump into the cache, and print where it is."

    override fun helpEpilog(context: Context): String =
        "A download cut short resumes when run again. Each file is checked against Wikimedia's sum " +
            "before it is kept. On Toolforge a dump over 1 GB is refused unless --allow-large: every tool " +
            "shares Wikimedia's limit of three connections, and /public/dumps already has the dumps."

    private val wiki: String by argument(help = "The wiki's database name, such as enwiktionary.")

    private val set: DumpSet by setOption()

    private val date: LocalDate? by dateOption()

    private val mirror: String? by
        option("--mirror", help = "Download from this mirror, such as https://dumps.wikimedia.your.org.")

    private val connections: Int by
        option("--connections", help = "Files downloaded at once, at most 3.")
            .int()
            .restrictTo(1..WikimediaDumps.MAX_CONNECTIONS)
            .default(WikimediaDumps.DEFAULT_CONNECTIONS)

    private val dryRun: Boolean by
        option("--dry-run", help = "Say what would be downloaded, and download nothing.").flag()

    private val allowLarge: Boolean by
        option("--allow-large", help = "On Toolforge, download a dump over 1 GB.").flag()

    override suspend fun run() {
        val cache = cache()
        val dumps = dumps(connections, mirror)
        val day = date
        val release =
            failingClearly { if (day == null) dumps.latest(wiki, set) else dumps.release(wiki, day, set) }
                ?: throw CliktError(
                    "Wikimedia has no finished ${set.id} dump of $wiki${date?.let { " on $it" }.orEmpty()}"
                )
        cache.find(wiki, set, release.date)?.let {
            echo("already there", err = true)
            echo(it.directory.toString())
            return
        }
        echo(
            "${set.id} dump of $wiki on ${release.date}: ${release.files.size} files, " +
                sizeOf(release.size),
            err = true,
        )
        if (dryRun) return
        if (environment.onToolforge() && (release.size ?: 0) > TOOLFORGE_LIMIT && !allowLarge) {
            throw CliktError(
                "this dump is over 1 GB and this is Toolforge; read /public/dumps, or pass --allow-large"
            )
        }
        val dump =
            failingClearly(" Run the same command again to resume.") { cache.fetch(release, dumps, ::show) }
        if (interactive) echo("", err = true)
        echo(dump.directory.toString())
    }

    private val interactive: Boolean
        get() = currentContext.terminal.terminalInfo.outputInteractive

    @OptIn(ExperimentalAtomicApi::class) private val mostDone = AtomicInt(-1)

    /**
     * Draws [progress] on one line of standard error on a terminal, or a line a file elsewhere: once for each
     * count of files done, however many downloads report it at once and whatever older count one still holds.
     */
    @OptIn(ExperimentalAtomicApi::class)
    private fun show(progress: DumpProgress) {
        if (interactive) {
            val total = progress.totalBytes
            val share = if (total == null || total <= 0) "" else " ${progress.bytes * PERCENT / total}%"
            echo(
                "\r${progress.filesDone}/${progress.files} files, ${sizeOf(progress.bytes)}$share   ",
                trailingNewline = false,
                err = true,
            )
        } else if (mostDone.fetchThenUpdate { maxOf(it, progress.filesDone) } < progress.filesDone) {
            echo("${progress.filesDone}/${progress.files} files, ${sizeOf(progress.bytes)}", err = true)
        }
    }
}

/** `kwikibot dump list`: what the cache holds. */
internal class DumpList(environment: CliEnvironment) : DumpCommand("list", environment) {
    override fun help(context: Context): String = "List the dumps in the cache."

    override suspend fun run() {
        val cache = cache()
        val dumps = cache.list()
        if (dumps.isEmpty()) return echo("no dumps in ${cache.root}")
        for (dump in dumps.sortedWith(compareBy({ it.wiki }, { it.set.id }, { it.date }))) {
            val state = if (dump.isComplete) "complete" else "partial, ${dump.missing.size} files missing"
            echo(
                "${dump.wiki}  ${dump.set.id}  ${dump.date}  ${sizeOf(dump.size)}  $state  ${dump.directory}"
            )
        }
    }
}

/** `kwikibot dump verify`: hashes the cache's files again. */
internal class DumpVerify(environment: CliEnvironment) : DumpCommand("verify", environment) {
    override fun help(context: Context): String =
        "Check every file of the cache's dumps against its sum again."

    private val wiki: String? by argument(help = "Only this wiki's dumps.").optional()

    private val set: DumpSet? by
        option("--set", help = "Only this set.").convert { requireNotNull(DumpSet.of(it)) { "unknown set" } }

    private val date: LocalDate? by dateOption()

    override suspend fun run() {
        val dumps = cached(wiki, set, date)
        if (dumps.isEmpty()) throw CliktError("no dumps to check")
        var bad = 0
        for (dump in dumps) {
            val failed = cache().verify(dump)
            bad += failed.size
            val verdict =
                if (failed.isEmpty()) "good"
                else "bad: ${failed.joinToString()}${if (dump.isReadOnly) "" else ", removed"}"
            echo("${dump.wiki}  ${dump.set.id}  ${dump.date}  $verdict")
        }
        if (bad > 0) throw ProgramResult(1)
    }
}

/** `kwikibot dump prune`: removes older dumps. */
internal class DumpPrune(environment: CliEnvironment) : DumpCommand("prune", environment) {
    override fun help(context: Context): String = "Remove all but the newest dumps of each wiki and set."

    private val keep: Int by
        option("--keep", help = "How many of each to keep. 1 unless given.")
            .int()
            .restrictTo(min = 0)
            .default(1)

    private val maxSize: Long? by
        option("--max-size", help = "Then remove the oldest until the cache is under this, such as 50G.")
            .convert { bytesOf(it) }

    private val dryRun: Boolean by
        option("--dry-run", help = "Say what would be removed, and remove nothing.").flag()

    override suspend fun run() {
        val removed = cache().prune(keep, maxSize, dryRun)
        if (removed.isEmpty()) return echo("nothing to remove")
        val verb = if (dryRun) "would remove" else "removed"
        for (dump in removed) echo("$verb ${dump.wiki}  ${dump.set.id}  ${dump.date}  ${sizeOf(dump.size)}")
    }
}

/** `kwikibot dump rm`: removes one dump. */
internal class DumpRemove(environment: CliEnvironment) : DumpCommand("rm", environment) {
    override fun help(context: Context): String = "Remove one dump from the cache."

    private val wiki: String by argument(help = "The wiki's database name.")

    private val date: LocalDate by argument(help = "The release's date, 2026-11-01.").convert { dateOf(it) }

    private val set: DumpSet by setOption()

    override suspend fun run() {
        val dump =
            cache().list().firstOrNull { it.wiki == wiki && it.set == set && it.date == date }
                ?: throw CliktError("the cache has no ${set.id} dump of $wiki on $date")
        try {
            cache().remove(dump)
        } catch (e: IllegalStateException) {
            throw CliktError(displayable(messageOf(e)), e)
        }
        echo("removed ${dump.wiki}  ${set.id}  $date")
    }
}

/** Runs [block], turning what Wikimedia or the cache refuses into a message, with [hint] after it. */
private suspend fun <T> failingClearly(hint: String = "", block: suspend () -> T): T =
    try {
        block()
    } catch (e: WikiError) {
        throw CliktError(displayable(messageOf(e) + hint), e)
    } catch (e: IllegalStateException) {
        throw CliktError(displayable(messageOf(e) + hint), e)
    } catch (e: IllegalArgumentException) {
        throw CliktError(displayable(messageOf(e)), e)
    }

/** A date written `2026-11-01` or `20261101`. */
internal fun dateOf(text: String): LocalDate =
    runCatching { LocalDate.parse(text) }.getOrNull()
        ?: COMPACT.matchEntire(text)?.let { match ->
            val [year, month, day] = match.destructured
            runCatching { LocalDate(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
        }
        ?: throw IllegalArgumentException("expected a date such as 2026-11-01, not '$text'")

/** A size written `50G`, `500M`, `1.5T` or in bytes. */
internal fun bytesOf(text: String): Long {
    val unit = UNITS[text.lastOrNull()?.uppercaseChar()]
    val number = (if (unit == null) text else text.dropLast(1)).toDoubleOrNull()
    require(number != null && number >= 0) { "expected a size such as 50G, not '$text'" }
    return (number * (unit ?: 1L)).toLong()
}

/** [bytes] as people read a size, `2.0 GB`, or `unknown size` when it is not known. */
internal fun sizeOf(bytes: Long?): String {
    if (bytes == null) return "unknown size"
    val unit =
        UNITS.entries.sortedByDescending { it.value }.firstOrNull { bytes >= it.value }
            ?: return "$bytes bytes"
    return "${(bytes * TENTHS / unit.value) / TENTHS_DOUBLE} ${unit.key}B"
}

private val COMPACT = Regex("""^(\d{4})(\d{2})(\d{2})$""")

private val UNITS = mapOf('K' to 1_000L, 'M' to 1_000_000L, 'G' to 1_000_000_000L, 'T' to 1_000_000_000_000L)

/** The size above which a dump is not downloaded on Toolforge unless asked to. */
private const val TOOLFORGE_LIMIT = 1_000_000_000L

private const val PERCENT = 100

private const val TENTHS = 10

private const val TENTHS_DOUBLE = 10.0
