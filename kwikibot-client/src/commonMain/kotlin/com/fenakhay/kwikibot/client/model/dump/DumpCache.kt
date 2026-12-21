package com.fenakhay.kwikibot.client.model.dump

import com.fenakhay.kwikibot.client.NotCoverable
import com.fenakhay.kwikibot.client.internal.ioDispatcher
import com.fenakhay.kwikibot.client.internal.temporaryDirectory
import com.fenakhay.kwikibot.net.environmentVariable
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Clock
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Wikimedia's dumps kept on disk: fetched once, resumed when a fetch was cut short, checked against their
 * sums, listed, and pruned when they are no longer wanted.
 *
 * ```
 * val dumps = WikimediaDumps(WikiHttpClient.create(), userAgent)
 * val dump = DumpCache.default()!!.fetchLatest("enwiktionary", dumps)
 * dump.flow(namespaces = setOf(0)).collect { page -> … }
 * ```
 *
 * Releases are kept where the dump server keeps them, `other/<dataset>/<wiki>/<date>/xml/bzip2/` for a
 * content export and `<wiki>/<YYYYMMDD>/` for a legacy dump, under [root]. The same layout is looked for
 * under each of [readOnlyRoots], which on Toolforge is the `/public/dumps/public` copy every tool can read: a
 * release found there complete is read where it is, never downloaded or copied.
 *
 * Only one process fetches or removes a release at a time; another that tries is refused until the first is
 * done, or has gone without letting go, which a lock left for two minutes shows. Reading needs no lock.
 * Nothing is ever deleted that the cache did not write: a release's files are removed by name, never by
 * walking a directory.
 *
 * @param root where releases are downloaded to.
 * @param readOnlyRoots directories with the same layout to read releases from, without changing anything
 *   there.
 */
public class DumpCache(public val root: Path, public val readOnlyRoots: List<Path> = toolforgeRoots()) {

    /** What lock times and the notes beside files are measured by, which a test sets. */
    internal var clock: Clock = Clock.System

    /** How many bytes the disk a path is on has free, or `null` when it cannot say, which a test sets. */
    internal var freeSpace: (Path) -> Long? = ::freeBytes

    /** Every release in [root], complete or not; [find] also looks in [readOnlyRoots]. */
    public fun list(): List<CachedDump> = exportsIn(root) + legacyIn(root)

    /**
     * The newest complete release of [set] of [wiki], or the one made on [date]: from [root] first, then from
     * [readOnlyRoots]. `null` when there is none.
     */
    public fun find(
        wiki: String,
        set: DumpSet = DumpSet.Export.CURRENT,
        date: LocalDate? = null,
    ): CachedDump? {
        Catalog.requireWiki(wiki)
        val dates = if (date == null) datesOf(wiki, set) else listOf(date)
        return dates.firstNotNullOfOrNull { day ->
            roots().firstNotNullOfOrNull { [path, readOnly] ->
                releaseIn(path, wiki, set, day, readOnly)?.takeIf { it.isComplete }
            }
        }
    }

    /**
     * Downloads what [root] does not have yet of [release], resuming what an earlier fetch left, and gives
     * the release as it now is on disk. A release already complete in one of [readOnlyRoots] is given from
     * there.
     *
     * Files are downloaded [WikimediaDumps.connections] at a time. One that fails does not stop the others:
     * the failures are raised together once the rest are done, and running the fetch again picks up where it
     * stopped. [progress] hears of every file's progress, from several threads at once when several files are
     * underway.
     *
     * @throws IllegalStateException when another process is fetching or removing the release, or the disk has
     *   not the room for what is missing.
     * @throws com.fenakhay.kwikibot.model.WikiError.Transport when a file cannot be downloaded or does not
     *   hash to its sum.
     */
    public suspend fun fetch(
        release: DumpRelease,
        dumps: WikimediaDumps,
        progress: (DumpProgress) -> Unit = {},
    ): CachedDump {
        readOnlyRoots
            .firstNotNullOfOrNull { releaseIn(it, release.wiki, release.set, release.date, true) }
            ?.takeIf { it.isComplete }
            ?.let {
                return it
            }
        val directory = Path(root, release.directory)
        val lock = DumpLock.acquire(DumpLock.pathOf(directory, release.set), clock)
        try {
            coroutineScope {
                val heartbeat = launch {
                    while (true) {
                        delay(DumpLock.HEARTBEAT)
                        lock.beat()
                    }
                }
                try {
                    download(release, dumps, directory, progress)
                } finally {
                    heartbeat.cancel()
                }
            }
        } finally {
            lock.release()
        }
        return releaseIn(root, release.wiki, release.set, release.date, false)!!
    }

    /**
     * The newest finished release of [set] of [wiki], from disk when it is already there and fetched
     * otherwise. When the server has no finished release the newest on disk is given.
     *
     * @throws IllegalStateException when there is none anywhere.
     */
    public suspend fun fetchLatest(
        wiki: String,
        dumps: WikimediaDumps,
        set: DumpSet = DumpSet.Export.CURRENT,
        progress: (DumpProgress) -> Unit = {},
    ): CachedDump {
        val release =
            dumps.latest(wiki, set)
                ?: return checkNotNull(find(wiki, set)) { "$wiki has no finished ${set.id} dump" }
        return find(wiki, set, release.date) ?: fetch(release, dumps, progress)
    }

    /**
     * Hashes every file of [dump] there is, and gives the names of those that do not hash to their sums. In
     * [root], those are removed, for the next fetch to download them again; in a read-only directory they are
     * only reported.
     */
    public suspend fun verify(dump: CachedDump, progress: (DumpProgress) -> Unit = {}): List<String> {
        val bad = mutableListOf<String>()
        var bytes = 0L
        val total = totalSize(dump.expected)
        dump.expected.forEachIndexed { index, file ->
            val path = Path(dump.directory, file.name)
            val size = sizeOf(path)
            if (size != null) {
                val checksum = Checksum.of(file)
                val digest = checksum.digest()
                withContext(ioDispatcher) { hashFile(path, digest) }
                if (!checksum.matches(digest)) bad += file.name
                bytes += size
            }
            progress(DumpProgress(file.name, bytes, total, index + 1, dump.expected.size))
        }
        if (bad.isNotEmpty() && !dump.isReadOnly) {
            bad.forEach {
                SystemFileSystem.delete(requireInside(Path(dump.directory, it)), mustExist = false)
            }
        }
        return bad
    }

    /**
     * Removes [dump]'s files, and its directories once nothing else is left in them.
     *
     * @throws IllegalArgumentException for a release in a read-only directory.
     * @throws IllegalStateException when another process is fetching or removing it.
     */
    public suspend fun remove(dump: CachedDump) {
        require(!dump.isReadOnly) { "$dump is in a directory the cache only reads" }
        val lock = DumpLock.acquire(DumpLock.pathOf(dump.directory, dump.set), clock)
        try {
            for (file in dump.expected) {
                for (name in listOf(file.name, ".${file.name}.part", ".${file.name}.part.json")) {
                    SystemFileSystem.delete(requireInside(Path(dump.directory, name)), mustExist = false)
                }
            }
            val manifest = Manifest.read(dump.directory)
            manifest.sets.remove(dump.set.id)
            Manifest.write(dump.directory, manifest)
            if (manifest.sets.isEmpty())
                SystemFileSystem.delete(Path(dump.directory, SHA256SUMS), mustExist = false)
        } finally {
            lock.release()
        }
        removeEmptyDirectories(dump.directory)
    }

    /**
     * Removes all but the newest [keep] releases of each wiki and set in [root], then, while what is left is
     * more than [maxBytes], the oldest of what is left. A release being fetched is left alone. Gives what was
     * removed, or with [dryRun] what would be, without removing anything.
     */
    public suspend fun prune(
        keep: Int = 1,
        maxBytes: Long? = null,
        dryRun: Boolean = false,
    ): List<CachedDump> {
        require(keep >= 0) { "keep cannot be negative" }
        val all = list().filterNot { DumpLock.isHeld(DumpLock.pathOf(it.directory, it.set), clock) }
        val chosen =
            all.groupBy { it.wiki to it.set }
                .values
                .flatMap { releases -> releases.sortedByDescending { it.date }.drop(keep) }
                .toMutableList()
        if (maxBytes != null) {
            var size = all.sumOf { it.size } - chosen.sumOf { it.size }
            for (release in all.sortedBy { it.date }) {
                if (size <= maxBytes) break
                if (release !in chosen) {
                    chosen += release
                    size -= release.size
                }
            }
        }
        if (!dryRun) chosen.forEach { remove(it) }
        return chosen
    }

    private suspend fun download(
        release: DumpRelease,
        dumps: WikimediaDumps,
        directory: Path,
        progress: (DumpProgress) -> Unit,
    ) {
        val manifest = Manifest.read(directory)
        val previous = manifest.sets[release.set.id]
        for (file in release.files) {
            val before = previous?.let { entry -> entry.files.firstOrNull { it.name == file.name } }
            if (before != null && Checksum.of(before).toString() != Checksum.of(file).toString()) {
                SystemFileSystem.delete(requireInside(Path(directory, file.name)), mustExist = false)
            }
        }
        val verified =
            if (previous == null) emptyMap()
            else previous.verifiedAt.filterKeys { name -> release.files.any { it.name == name } }
        manifest.sets[release.set.id] =
            Manifest.Entry(
                dumps.urlOf(release, release.files.first(), primary = true).substringBeforeLast('/'),
                clock.now().toString(),
                release.files,
                verified.toMutableMap(),
            )
        Manifest.write(directory, manifest)
        if (release.set is DumpSet.Export) writeWhole(Path(directory, SHA256SUMS), sumsOf(release))
        val missing =
            release.files.filter { file ->
                sizeOf(Path(directory, file.name)).let {
                    it == null || (file.size != null && it != file.size)
                }
            }
        requireRoom(directory, missing)
        fetchFiles(release, dumps, directory, missing, manifest, progress)
    }

    @OptIn(ExperimentalAtomicApi::class)
    private suspend fun fetchFiles(
        release: DumpRelease,
        dumps: WikimediaDumps,
        directory: Path,
        missing: List<DumpFile>,
        manifest: Manifest,
        progress: (DumpProgress) -> Unit,
    ) {
        val bytes = AtomicLong(release.files.filterNot { it in missing }.sumOf { it.size ?: 0L })
        val done = AtomicInt(release.files.size - missing.size)
        val writing = Mutex()
        val failures = mutableListOf<Throwable>()
        val connections = Semaphore(dumps.connections)
        supervisorScope {
            for (file in missing) {
                launch {
                    connections.withPermit {
                        var counted = 0L
                        val result = runCatching {
                            ResumableDownload(dumps, release, file, directory, clock).run { received ->
                                val total = bytes.addAndFetch(received - counted)
                                counted = received
                                progress(
                                    DumpProgress(
                                        file.name,
                                        total,
                                        release.size,
                                        done.load(),
                                        release.files.size,
                                    )
                                )
                            }
                        }
                        writing.withLock {
                            result
                                .onSuccess {
                                    manifest.sets.getValue(release.set.id).verifiedAt[file.name] =
                                        clock.now().toString()
                                    Manifest.write(directory, manifest)
                                    progress(
                                        DumpProgress(
                                            file.name,
                                            bytes.load(),
                                            release.size,
                                            done.incrementAndFetch(),
                                            release.files.size,
                                        )
                                    )
                                }
                                .onFailure { failures += it }
                        }
                    }
                }
            }
        }
        failures.firstOrNull()?.let { first ->
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    /** Refuses to start downloading [missing] when the disk [directory] is on has not the room for it. */
    private fun requireRoom(directory: Path, missing: List<DumpFile>) {
        val needed = missing.sumOf { file ->
            (file.size ?: 0L) - (sizeOf(Path(directory, ".${file.name}.part")) ?: 0L)
        }
        val free = freeSpace(directory) ?: return
        check(needed <= free) { "the release needs $needed more bytes and $directory has $free free" }
    }

    /** Every root, the writable one first, with whether it is read-only. */
    private fun roots(): List<Pair<Path, Boolean>> = listOf(root to false) + readOnlyRoots.map { it to true }

    /** The dates any root has a release of [set] of [wiki] for, newest first. */
    private fun datesOf(wiki: String, set: DumpSet): List<LocalDate> {
        val format = if (set is DumpSet.Export) LocalDate.Formats.ISO else COMPACT
        return roots()
            .flatMap { [base] -> childrenUnder(base, wikiDirectoryOf(wiki, set)) }
            .mapNotNull { runCatching { format.parse(it.name) }.getOrNull() }
            .distinct()
            .sortedDescending()
    }

    private fun exportsIn(base: Path): List<CachedDump> =
        DumpSet.Export.entries.flatMap { set ->
            childrenUnder(base, "$OTHER/${set.dataset}").flatMap { wiki ->
                childrenOf(wiki).mapNotNull { day ->
                    val date = runCatching { LocalDate.Formats.ISO.parse(day.name) }.getOrNull()
                    if (date == null || runCatching { Catalog.requireWiki(wiki.name) }.isFailure) null
                    else releaseIn(base, wiki.name, set, date, false)
                }
            }
        }

    private fun legacyIn(base: Path): List<CachedDump> =
        childrenOf(base)
            .filter { it.name != OTHER && runCatching { Catalog.requireWiki(it.name) }.isSuccess }
            .flatMap { wiki ->
                childrenOf(wiki).flatMap { day ->
                    val date = runCatching { COMPACT.parse(day.name) }.getOrNull()
                    val sets = Manifest.read(day).sets.keys
                    if (date == null) emptyList()
                    else
                        DumpSet.Legacy.entries
                            .filter { it.id in sets }
                            .mapNotNull { releaseIn(base, wiki.name, it, date, false) }
                }
            }

    private fun childrenOf(directory: Path): List<Path> =
        if (isDirectory(directory)) SystemFileSystem.list(directory).toList() else emptyList()

    /**
     * The entries of the directory [relative] names in [base], or none where it is not a directory. Each
     * directory on the way is looked at before the next, because where a file stands in the way Linux fails
     * the look instead of finding nothing there, as macOS and Windows do.
     */
    private fun childrenUnder(base: Path, relative: String): List<Path> {
        var directory = base
        for (name in relative.split('/')) {
            if (!isDirectory(directory)) return emptyList()
            directory = Path(directory, name)
        }
        return childrenOf(directory)
    }

    private fun isDirectory(path: Path): Boolean = SystemFileSystem.metadataOrNull(path)?.isDirectory == true

    /**
     * [path], once it is known to lie in [root] and in no read-only root, so that a link in a release's
     * directory cannot make a removal reach elsewhere.
     */
    private fun requireInside(path: Path): Path {
        val resolved = canonical(path)
        require(isUnder(resolved, canonical(root))) {
            "$path is not in the cache at $root"
        }
        require(readOnlyRoots.none { resolved.startsWith(canonical(it)) }) {
            "$path is in a directory the cache only reads"
        }
        return path
    }

    /**
     * [path] with its links and relative parts resolved, as far as it exists: the part that does not exist
     * yet is added back as it was written.
     */
    private fun canonical(path: Path): String {
        val existing = existingAncestor(path) ?: return path.toString()
        return SystemFileSystem.resolve(existing).toString() +
            path.toString().removePrefix(existing.toString())
    }

    /** Removes [directory] and the directories above it up to [root] while each is empty. */
    private fun removeEmptyDirectories(directory: Path) {
        var current: Path? = directory
        val base = root.toString()
        while (current != null && current.toString().length > base.length && childrenOf(current).isEmpty()) {
            SystemFileSystem.delete(current, mustExist = false)
            current = current.parent
        }
    }

    /** Where the cache is kept unless told otherwise, and the directories it reads. */
    public companion object {
        /**
         * The cache in the usual place: `KWIKIBOT_DUMP_CACHE` when it is set; on Toolforge, the job's own
         * scratch directory, since writing dumps to Toolforge's shared disk is discouraged; otherwise
         * `kwikibot/dumps` in `XDG_CACHE_HOME`, `LOCALAPPDATA` or `~/.cache`. `null` when none of these can
         * be found.
         */
        @NotCoverable("reads the real disk and environment")
        public fun default(): DumpCache? = defaultIn(::environmentVariable, toolforgeRoots())

        /** [default] where [variable] reads the environment and [publicRoots] are Toolforge's dumps. */
        internal fun defaultIn(variable: (String) -> String?, publicRoots: List<Path>): DumpCache? {
            val explicit = variable(CACHE_VARIABLE)?.takeIf { it.isNotBlank() }
            val base =
                when {
                    explicit != null -> Path(explicit)
                    publicRoots.isNotEmpty() || variable(TOOL_DATA_DIR) != null ->
                        Path(temporaryDirectory, "kwikibot-dumps")
                    else -> userCache(variable)?.let { Path(it, "kwikibot", "dumps") }
                }
            return base?.let { DumpCache(it, publicRoots) }
        }

        /**
         * Toolforge's read-only copy of Wikimedia's dumps when this runs on Toolforge or Cloud VPS, else
         * none.
         */
        @NotCoverable("looks for Toolforge's dumps on the real disk, which only Toolforge has")
        public fun toolforgeRoots(): List<Path> = existing(Path(PUBLIC_DUMPS))

        /** [directory] when it exists, else none. */
        internal fun existing(directory: Path): List<Path> =
            listOf(directory).filter { SystemFileSystem.exists(it) }

        /** Whether this runs on Toolforge or Cloud VPS, where the dumps are on a shared disk. */
        @NotCoverable("reads the real disk and environment")
        public fun onToolforge(): Boolean = onToolforgeWith(toolforgeRoots(), ::environmentVariable)

        /** [onToolforge] where [publicRoots] are Toolforge's dumps and [variable] reads the environment. */
        internal fun onToolforgeWith(publicRoots: List<Path>, variable: (String) -> String?): Boolean =
            publicRoots.isNotEmpty() || variable(TOOL_DATA_DIR) != null

        private fun userCache(variable: (String) -> String?): Path? {
            val xdg = variable("XDG_CACHE_HOME")
            if (!xdg.isNullOrBlank()) return Path(xdg)
            val local = variable("LOCALAPPDATA")
            if (!local.isNullOrBlank()) return Path(local)
            val home = variable("HOME") ?: variable("USERPROFILE")
            return if (home.isNullOrBlank()) null else Path(home, ".cache")
        }

        /**
         * The release of [set] of [wiki] made on [date] under [base], or `null` when nothing says what it
         * holds.
         */
        internal fun releaseIn(
            base: Path,
            wiki: String,
            set: DumpSet,
            date: LocalDate,
            readOnly: Boolean,
        ): CachedDump? {
            val directory = Path(base, directoryOf(wiki, set, date))
            if (!SystemFileSystem.exists(directory)) return null
            val files =
                when (val entry = Manifest.read(directory).sets[set.id]) {
                    null ->
                        when (set) {
                            is DumpSet.Export ->
                                readSmall(Path(directory, SHA256SUMS))?.let {
                                    runCatching { Catalog.checksums(it) }.getOrNull()
                                }
                            is DumpSet.Legacy ->
                                readSmall(Path(directory, STATUS))
                                    ?.let {
                                        runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull()
                                    }
                                    ?.let { runCatching { Catalog.legacyFiles(it, set) }.getOrNull() }
                        }
                    else -> entry.files
                }
            return files
                ?.takeIf { it.isNotEmpty() }
                ?.let { CachedDump(wiki, set, date, directory, readOnly, it) }
        }

        /**
         * The release in [directory], kept as Wikimedia's dump server keeps it: a content export in
         * `other/<dataset>/<wiki>/<YYYY-MM-DD>/xml/bzip2`, with its `SHA256SUMS`, or a legacy dump in
         * `<wiki>/<YYYYMMDD>`, with its `dumpstatus.json`, as on a mirror or Toolforge's `/public/dumps`. It
         * is read where it is, as a read-only release, its articles before its multistream dump when a legacy
         * directory holds both. `null` when [directory] is not such a release.
         */
        public fun open(directory: Path): CachedDump? {
            if (SystemFileSystem.metadataOrNull(directory)?.isDirectory != true) return null
            val path = SystemFileSystem.resolve(directory)
            return exportAt(path) ?: legacyAt(path)
        }

        /** The export at [path], which is `<base>/other/<dataset>/<wiki>/<YYYY-MM-DD>/xml/bzip2`. */
        private fun exportAt(path: Path): CachedDump? {
            val above = ancestors(path, EXPORT_DEPTH) ?: return null
            val [bzip2, xml, day] = above
            val [wiki, dataset, other] = above.subList(EXPORT_WIKI, above.lastIndex)
            val laidOut =
                bzip2.name == "bzip2" && xml.name == "xml" && other.name == OTHER && isWiki(wiki.name)
            val set = DumpSet.Export.entries.firstOrNull { it.dataset == dataset.name }
            val date = runCatching { LocalDate.Formats.ISO.parse(day.name) }.getOrNull()
            if (!laidOut || set == null || date == null) return null
            return releaseIn(above.last(), wiki.name, set, date, true)
        }

        /** The legacy release at [path], which is `<base>/<wiki>/<YYYYMMDD>`. */
        private fun legacyAt(path: Path): CachedDump? {
            val above = ancestors(path, LEGACY_DEPTH) ?: return null
            val date = runCatching { COMPACT.parse(above[0].name) }.getOrNull() ?: return null
            val wiki = above[1].name
            if (!isWiki(wiki)) return null
            return DumpSet.Legacy.entries.firstNotNullOfOrNull { releaseIn(above[2], wiki, it, date, true) }
        }

        /**
         * [path] and the [count] less one directories above it, nearest first, or `null` when it has fewer.
         */
        private fun ancestors(path: Path, count: Int): List<Path>? =
            generateSequence(path) { it.parent }.take(count).toList().takeIf { it.size == count }

        private fun isWiki(name: String): Boolean = runCatching { Catalog.requireWiki(name) }.isSuccess

        /** The variable that says where the cache is. */
        public const val CACHE_VARIABLE: String = "KWIKIBOT_DUMP_CACHE"

        private const val PUBLIC_DUMPS = "/public/dumps/public"
        private const val TOOL_DATA_DIR = "TOOL_DATA_DIR"
        private const val SHA256SUMS = "SHA256SUMS"
        private const val STATUS = "dumpstatus.json"
        private const val OTHER = "other"

        /** How many directories an export's path holds, from its `bzip2` up to the one `other` is in. */
        private const val EXPORT_DEPTH = 7

        /** How far above an export's `bzip2` directory its wiki's is. */
        private const val EXPORT_WIKI = 3

        /** How many directories a legacy release's path holds, from its date up to the one its wiki is in. */
        private const val LEGACY_DEPTH = 3
    }
}

/** Where a wiki's releases of [set] are, one directory a date. */
private fun wikiDirectoryOf(wiki: String, set: DumpSet): String =
    when (set) {
        is DumpSet.Export -> "other/${set.dataset}/$wiki"
        is DumpSet.Legacy -> wiki
    }

/** A `SHA256SUMS` file for [release], as the server writes one. */
private fun sumsOf(release: DumpRelease): String =
    release.files.joinToString("") { "${it.sha256}  ${it.name}\n" }
