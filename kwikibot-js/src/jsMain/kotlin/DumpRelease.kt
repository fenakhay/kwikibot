import com.fenakhay.kwikibot.client.model.dump.DumpRelease as ClientDumpRelease

/** One finished release of a dump, as the dump server has it. */
@JsExport
public class DumpRelease internal constructor(private val release: ClientDumpRelease) {

    /** The wiki's database name, such as `enwiktionary`. */
    public val wiki: String
        get() = release.wiki

    /** Which dump it is. */
    public val set: DumpSet
        get() = release.set.id.unsafeCast<DumpSet>()

    /** The day it was made, `2026-11-01`. */
    public val date: String
        get() = release.date.toString()

    /** Its files, in the order their pages come. */
    public val files: Array<DumpFile>
        get() = release.files.map(::DumpFile).toTypedArray()

    /** How many bytes its files hold together, or `null` when the server did not say for every one. */
    public val size: Double?
        get() = release.size?.toDouble()
}
