import com.fenakhay.kwikibot.client.model.dump.DumpProgress as ClientDumpProgress

/** How far a fetch or a check of a release has come. */
@JsExport
public class DumpProgress internal constructor(private val progress: ClientDumpProgress) {

    /** The file that last moved on. */
    public val file: String
        get() = progress.file

    /** How many bytes of the release are done, in every file together. */
    public val bytes: Double
        get() = progress.bytes.toDouble()

    /** How many bytes the release holds, or `null` when the server did not say for every file. */
    public val totalBytes: Double?
        get() = progress.totalBytes?.toDouble()

    /** How many of its files are done. */
    public val filesDone: Int
        get() = progress.filesDone

    /** How many files it has. */
    public val files: Int
        get() = progress.files
}
