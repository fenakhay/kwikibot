import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.model.file.UploadOutcome

/** What became of an upload. */
@JsExport
public class UploadResult
internal constructor(private val outcome: UploadOutcome, private val wiki: ClientWiki) {

    /**
     * `"uploaded"`, `"warned"`, when the wiki holds the bytes but wants its warnings acknowledged, or
     * `"refused"`.
     */
    public val kind: UploadKind
        get() =
            when (outcome) {
                is UploadOutcome.Uploaded -> "uploaded"
                is UploadOutcome.Warned -> "warned"
                is UploadOutcome.Refused -> "refused"
            }.unsafeCast<UploadKind>()

    /** On `"uploaded"`, the title the file now has. */
    public val title: String?
        get() = (outcome as? UploadOutcome.Uploaded)?.let { wiki.namespaces.format(it.title) }

    /** On `"uploaded"`, what the wiki knows about the stored file, when it said. */
    public val info: FileInfo?
        get() = (outcome as? UploadOutcome.Uploaded)?.info?.let(::FileInfo)

    /** On `"warned"`, the warnings by kind, such as `"duplicate"` or `"exists"`. */
    public val warnings: Record<String, String>?
        get() = (outcome as? UploadOutcome.Warned)?.warnings?.toRecord { it }

    /** On `"warned"`, what `publishStashed` takes, when the wiki gave one. */
    public val fileKey: String?
        get() = (outcome as? UploadOutcome.Warned)?.fileKey

    /** On `"warned"`, whether the only complaint is that an identical file is already here. */
    public val isDuplicateOnly: Boolean?
        get() = (outcome as? UploadOutcome.Warned)?.isDuplicateOnly

    /** On `"refused"`, the wiki's code for the refusal. */
    public val code: String?
        get() = (outcome as? UploadOutcome.Refused)?.code

    /** On `"refused"`, its text for a person. */
    public val detail: String?
        get() = (outcome as? UploadOutcome.Refused)?.detail
}
