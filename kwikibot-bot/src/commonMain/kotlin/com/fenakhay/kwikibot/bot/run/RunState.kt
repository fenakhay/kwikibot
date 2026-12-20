package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.bot.appending
import com.fenakhay.kwikibot.bot.readText
import com.fenakhay.kwikibot.model.RevisionId
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.Title
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.Sink
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/**
 * What a run has done, kept on disk as it happens, so a run that stops halfway can carry on where it left
 * off.
 *
 * Four files in [directory], each appended to and flushed as each page finishes, so a run killed at any
 * moment loses at most the page it was on:
 *
 * - `finished.tsv`: each finished page (saved, already right, skipped or missing) and how. A page that
 *   failed, was refused or was never reached is not finished, and a resumed run tries it again.
 * - `pins.tsv`: each page and the revision its outcome was decided on. A resumed run that reads the page at
 *   that revision leaves it without running the transform.
 * - `saves.jsonl`: each edit saved, with the revision it made and the one it replaced, for undoing a run.
 * - `failures.tsv`: each page that failed or was refused, with why, and each that finished after it had. The
 *   latest line for a page wins, so [failedPages] are the pages whose last outcome went wrong, which
 *   [BotRunBuilder.retryFailures] works through again.
 *
 * A fifth, `state.json`, says which wiki the directory belongs to, the version of the bot that wrote it and
 * when it was made. Pages are keyed by title, so one directory belongs to one wiki: the first run into it
 * binds it to the wiki its pages are on, and a run or a record on another wiki is refused. A directory
 * written before `state.json` existed is taken over as it is, and bound by the first run into it.
 *
 * Set on a run with [BotRunBuilder.state], and read back by setting [BotRunBuilder.resume]. A run without
 * `resume` only records. Pins assume the transform is the same one that made them; after changing a bot's
 * logic, give the state a new version, and what the old one wrote is put aside.
 */
public class RunState(
    /** Where the files are kept. Created if it does not exist. */
    public val directory: Path,
    /**
     * The version of the bot's logic this state is for, or `null` to take the directory as it is.
     *
     * When the directory was written under another version, its files are moved, never deleted, into
     * `previous-<old version>-<n>`, the first `n` from 1 that is free, and the state starts empty. A
     * directory with no version recorded takes this one without being put aside, since nothing says it was
     * another.
     */
    version: String?,
) : AutoCloseable {

    /** A state for [directory], whatever version wrote it. */
    public constructor(directory: Path) : this(directory, null)

    /** The version given when the state was made, which a run's own version cannot replace. */
    internal val givenVersion: String? = version

    private val finished = HashSet<String>()
    private val pins = HashMap<String, Long>()
    private val failures = LinkedHashMap<String, Failure>()
    private var header: StateHeader

    private lateinit var finishedFile: Sink
    private lateinit var pinsFile: Sink
    private lateinit var savesFile: Sink
    private lateinit var failuresFile: Sink

    /** Held while the files and what was read from them change, since a run's workers record at once. */
    private val lock = Mutex()

    init {
        SystemFileSystem.createDirectories(directory)
        val found = StateHeader.read(directory)
        header =
            when {
                found == null -> StateHeader.fresh(version).also { it.write(directory) }
                version == null || found.version == version -> found
                found.version == null -> found.copy(version = version).also { it.write(directory) }
                else -> {
                    putAside(found.version)
                    StateHeader.fresh(version).also { it.write(directory) }
                }
            }
        load()
    }

    /** How many pages earlier runs into this directory finished. */
    public suspend fun finishedCount(): Int = lock.withLock { finished.size }

    /** Whether a run into this directory already finished [ref]. */
    public suspend fun isFinished(ref: PageRef): Boolean = lock.withLock { key(ref) in finished }

    /** The revision [ref]'s outcome was last decided on, or `null` if it never was. */
    public suspend fun pin(ref: PageRef): RevisionId? = lock.withLock {
        pins[key(ref)]?.let { RevisionId(it) }
    }

    /**
     * The pages whose last outcome in a run into this directory was a failure or a refusal, oldest first.
     *
     * A page that failed and then finished is not among them, and one that failed again is listed once, where
     * its last failure puts it.
     */
    public suspend fun failedPages(): List<PageRef> = lock.withLock {
        val wiki = header.wiki ?: return@withLock emptyList()
        failures.values.map { PageRef(WikiId(wiki), Title.Local(Namespace(it.namespace), it.text)) }
    }

    /**
     * Records [outcome], decided on [revision] of the page.
     *
     * Saved edits pin the revision they made, since the transform has nothing left to do on it.
     *
     * @throws IllegalArgumentException if the page is on another wiki than the one this directory belongs to.
     */
    public suspend fun record(outcome: PageOutcome, revision: RevisionId?): Unit = lock.withLock {
        bind(outcome.ref.wiki)
        write(outcome, revision)
    }

    /**
     * Records [outcome] of an [actionRun]: an action done, or a page left alone, finishes the page, so a
     * resumed run passes it by, and a failed one is listed for [failedPages]. Nothing is pinned and nothing
     * is written for [undoRun], since an action is no edit to undo.
     *
     * @throws IllegalArgumentException if the page is on another wiki than the one this directory belongs to.
     */
    public suspend fun record(outcome: ActionOutcome): Unit = lock.withLock {
        bind(outcome.ref.wiki)
        val kind =
            when (outcome) {
                is ActionOutcome.Done -> "done"
                is ActionOutcome.Skipped -> "skipped"
                is ActionOutcome.Failed ->
                    return@withLock fail(outcome.ref, "failed", describe(outcome.error))
                is ActionOutcome.Pending,
                is ActionOutcome.NotAttempted -> return@withLock
            }
        val title = key(outcome.ref)
        if (finished.add(title)) finishedFile.line("$title\t$kind")
        if (failures.remove(title) != null) failuresFile.line("$title\t$kind")
    }

    /**
     * Binds the state to the wiki of [ref] if it is not bound yet, and answers whether a run should work on
     * [ref]: not when [resume] is set and an earlier run finished it.
     *
     * @throws IllegalArgumentException if [ref] is on another wiki than the one this directory belongs to.
     */
    internal suspend fun admit(ref: PageRef, resume: Boolean): Boolean = lock.withLock {
        bind(ref.wiki)
        !resume || key(ref) !in finished
    }

    /**
     * Readies the state for a run on [wiki], when the run knows it before it reads a page, under [version]
     * when one is given, as the constructor does with its own.
     *
     * @throws IllegalArgumentException if this directory belongs to another wiki.
     */
    internal suspend fun prepare(wiki: WikiId?, version: String?): Unit = lock.withLock {
        version?.let { change(it) }
        if (wiki != null) bind(wiki)
    }

    private fun change(version: String) {
        val current = header.version
        when {
            current == version -> Unit
            current == null -> {
                header = header.copy(version = version)
                header.write(directory)
            }
            else -> {
                closeFiles()
                putAside(current)
                finished.clear()
                pins.clear()
                failures.clear()
                header = StateHeader.fresh(version)
                header.write(directory)
                load()
            }
        }
    }

    private fun bind(wiki: WikiId) {
        when (val bound = header.wiki) {
            null -> {
                header = header.copy(wiki = wiki.dbName)
                header.write(directory)
            }
            wiki.dbName -> Unit
            else ->
                throw IllegalArgumentException(
                    "the run state in $directory belongs to $bound, not to $wiki; " +
                        "give $wiki a directory of its own"
                )
        }
    }

    private fun write(outcome: PageOutcome, revision: RevisionId?) {
        val title = key(outcome.ref)
        val kind =
            when (outcome) {
                is PageOutcome.Saved -> "saved"
                is PageOutcome.Unchanged -> "unchanged"
                is PageOutcome.Skipped -> "skipped"
                is PageOutcome.Missing -> "missing"
                is PageOutcome.Refused -> return fail(outcome.ref, "refused", outcome.outcome.detail)
                is PageOutcome.Failed -> return fail(outcome.ref, "failed", describe(outcome.error))
                is PageOutcome.Pending,
                is PageOutcome.NotAttempted -> return
            }

        if (finished.add(title)) finishedFile.line("$title\t$kind")
        if (failures.remove(title) != null) failuresFile.line("$title\t$kind")

        val decidedOn = if (outcome is PageOutcome.Saved) outcome.revision else revision
        if (decidedOn != null && pins.put(title, decidedOn.value) != decidedOn.value) {
            pinsFile.line("$title\t${decidedOn.value}")
        }

        if (outcome is PageOutcome.Saved) savesFile.line(saveRecord(title, outcome))
    }

    private fun fail(ref: PageRef, kind: String, reason: String) {
        val title = key(ref)
        val namespace = ref.title.namespace.id
        val _ = failures.remove(title)
        failures[title] = Failure(namespace, ref.title.text)
        failuresFile.line("$title\t$kind\t${oneLine(reason)}\t$namespace\t${oneLine(ref.title.text)}")
    }

    /** Closes the files. Called once the run that records into them is over. */
    override fun close() {
        closeFiles()
    }

    private fun closeFiles() {
        finishedFile.close()
        pinsFile.close()
        savesFile.close()
        failuresFile.close()
    }

    /** Reads what the files say, and opens them to add to. */
    private fun load() {
        read(FINISHED).mapTo(finished) { it.substringBefore('\t') }
        for (line in read(PINS)) {
            val revision = line.substringAfterLast('\t').toLongOrNull() ?: continue
            pins[line.substringBeforeLast('\t')] = revision
        }
        for (line in read(FAILURES)) readFailure(line.split('\t'))

        finishedFile = open(FINISHED)
        pinsFile = open(PINS)
        savesFile = open(SAVES)
        failuresFile = open(FAILURES)
    }

    private fun readFailure(fields: List<String>) {
        val title = fields[0]
        val _ = failures.remove(title)
        if (fields.size < FAILURE_FIELDS || fields[1] !in FAILURE_KINDS) return
        val namespace = fields[NAMESPACE_FIELD].toIntOrNull() ?: return
        val text = fields[TEXT_FIELD].ifEmpty { null } ?: return
        failures[title] = Failure(namespace, text)
    }

    /** Moves the files a run writes into `previous-<version>-<n>`, leaving anything else where it is. */
    private fun putAside(version: String) {
        val name = version.map { if (it in SAFE) it else '_' }.joinToString("").take(MAX_VERSION_NAME)
        val target =
            generateSequence(1) { it + 1 }
                .map { Path(directory, "previous-$name-$it") }
                .first { !SystemFileSystem.exists(it) }
        SystemFileSystem.createDirectories(target)
        for (file in listOf(FINISHED, PINS, SAVES, FAILURES, StateHeader.FILE)) {
            val path = Path(directory, file)
            if (SystemFileSystem.exists(path)) SystemFileSystem.atomicMove(path, Path(target, file))
        }
    }

    /**
     * The page [ref] names, as its records key it: without a `#fragment`, which names a part of the page and
     * not another one, and on one line, so that no title can add a record of its own to the file.
     */
    private fun key(ref: PageRef): String = oneLine(ref.title.copy(fragment = null).toString())

    private fun read(name: String): List<String> {
        val file = Path(directory, name)
        return if (SystemFileSystem.exists(file)) file.readText().lines().filter { it.isNotBlank() }
        else emptyList()
    }

    private fun open(name: String): Sink = Path(directory, name).appending()

    private fun Sink.line(text: String) {
        writeString(text + "\n")
        flush()
    }

    /** Where a failed page is, to name it again. */
    private class Failure(val namespace: Int, val text: String)

    private companion object {
        const val FINISHED = "finished.tsv"
        const val PINS = "pins.tsv"
        const val SAVES = "saves.jsonl"
        const val FAILURES = "failures.tsv"
        const val FAILURE_FIELDS = 5
        const val NAMESPACE_FIELD = 3
        const val TEXT_FIELD = 4
        const val MAX_VERSION_NAME = 64
        private val FAILURE_KINDS = setOf("failed", "refused")
        private val SAFE = ('a'..'z') + ('A'..'Z') + ('0'..'9') + listOf('.', '_', '-')
    }
}

/** What [error] says went wrong, or its kind when it says nothing. */
private fun describe(error: Throwable): String =
    error.message?.takeIf { it.isNotBlank() } ?: error::class.simpleName ?: "error"

/** [text] on one line, with its tabs and line breaks made spaces, for a field of a tab-separated file. */
private fun oneLine(text: String): String =
    text.map { if (it == '\t' || it == '\n' || it == '\r') ' ' else it }.joinToString("")
