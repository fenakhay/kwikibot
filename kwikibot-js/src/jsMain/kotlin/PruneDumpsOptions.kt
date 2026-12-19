/** What [pruneDumps] removes. Every field may be left out. */
@JsExport
public external interface PruneDumpsOptions {
    /** How many of the newest releases of each wiki and set to keep; 1 unless given. */
    public val keep: Int?

    /** How many bytes the releases kept may take together, removing the oldest first. */
    public val maxBytes: Double?

    /** Whether to only say what would be removed. */
    public val dryRun: Boolean?

    /** The directory dumps are kept in; `KWIKIBOT_DUMP_CACHE` or the user's cache directory unless given. */
    public val cache: String?
}
