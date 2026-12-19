import com.fenakhay.kwikibot.model.file.FileRepository as ClientFileRepository

/** Where a wiki's files come from. */
@JsExport
public class FileRepository internal constructor(private val repository: ClientFileRepository) {

    /** The internal name, such as `"local"` or `"shared"`. */
    public val name: String
        get() = repository.name

    /** The name meant for a reader, such as `"Wikimedia Commons"`. */
    public val displayName: String
        get() = repository.displayName

    /** Whether the files live on this wiki. */
    public val isLocal: Boolean
        get() = repository.isLocal

    /** Where a file's own page lives, or `null`. */
    public val url: String?
        get() = repository.url

    /** Where the files themselves are served from, or `null`. */
    public val rootUrl: String?
        get() = repository.rootUrl

    /** Whether this session may upload here. */
    public val canUpload: Boolean
        get() = repository.canUpload
}
