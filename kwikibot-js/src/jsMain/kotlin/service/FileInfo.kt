import com.fenakhay.kwikibot.model.file.FileInfo as ClientFileInfo
import kotlin.js.Date

/** One version of a file. */
@JsExport
public class FileInfo internal constructor(private val info: ClientFileInfo) {

    /** Where the file itself can be fetched, `""` on a version hidden from this account. */
    public val url: String
        get() = info.url

    /** The wiki page describing it, or `null`. */
    public val descriptionUrl: String?
        get() = info.descriptionUrl

    /** Its size in bytes. */
    public val size: Double
        get() = info.size.toDouble()

    /** Its width in pixels, `0` for one with no dimensions, such as audio. */
    public val width: Int
        get() = info.width

    /** Its height in pixels, `0` for one with no dimensions. */
    public val height: Int
        get() = info.height

    /** Whether it has pixel dimensions. */
    public val hasDimensions: Boolean
        get() = info.hasDimensions

    /** The MIME type, such as `"image/jpeg"`, or `null`. */
    public val mimeType: String?
        get() = info.mimeType

    /** How MediaWiki classifies it, such as `"BITMAP"` or `"AUDIO"`, or `null`. */
    public val mediaType: String?
        get() = info.mediaType

    /** The content hash, or `null`. */
    public val sha1: String?
        get() = info.sha1

    /** When this version was uploaded, or `null`. */
    public val timestamp: Date?
        get() = info.timestamp?.let(::dateOf)

    /** Who uploaded it, or `null`. */
    public val user: String?
        get() = info.user

    /** The upload summary, or `null`. */
    public val comment: String?
        get() = info.comment
}
