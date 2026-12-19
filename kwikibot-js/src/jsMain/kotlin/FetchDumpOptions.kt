/** What [fetchDump] fetches and how. Every field but [contact] may be left out. */
@JsExport
public external interface FetchDumpOptions {
    /** A URL or email address Wikimedia's operators can reach you at, which their policy asks for. */
    public val contact: String

    /** Which dump: `"current"` unless given. */
    public val set: DumpSet?

    /** The day of the release, `2026-11-01`; the newest finished one unless given. */
    public val date: String?

    /** A mirror to download the files from, such as `https://dumps.wikimedia.your.org`. */
    public val mirror: String?

    /** How many files to download at once, from 1 to 3; 2 unless given. */
    public val connections: Int?

    /** The directory to keep dumps in; `KWIKIBOT_DUMP_CACHE` or the user's cache directory unless given. */
    public val cache: String?

    /** Called as the download moves on. */
    public val onProgress: ((progress: DumpProgress) -> Unit)?
}
