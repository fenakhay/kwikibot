import com.fenakhay.kwikibot.client.model.dump.DumpFile as ClientDumpFile

/** One file of a release, as the dump server lists it. */
@JsExport
public class DumpFile internal constructor(private val file: ClientDumpFile) {

    /** The file's name, such as `enwiktionary-2026-11-01-p1p9000000.xml.bz2`. */
    public val name: String
        get() = file.name

    /** Its size in bytes, or `null` when the server did not say. */
    public val size: Double?
        get() = file.size?.toDouble()

    /** Its SHA-256 sum in hex, which a content export gives. */
    public val sha256: String?
        get() = file.sha256

    /** Its SHA-1 sum in hex, which a legacy dump gives. */
    public val sha1: String?
        get() = file.sha1
}
