import com.fenakhay.kwikibot.model.file.FileInfo as ClientFileInfo

/** The upload history of one file. */
@JsExport
public class FileVersions
internal constructor(
    /** The file, prefix included. */
    public val title: String,
    private val found: List<ClientFileInfo>,
) {
    /** Each version, newest first. */
    public val versions: Array<FileInfo>
        get() = found.map(::FileInfo).toTypedArray()
}
