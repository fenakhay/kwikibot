import com.fenakhay.kwikibot.protocol.ParamDescription as ClientParamDescription

/** One parameter of an API module, as the wiki describes it. */
@JsExport
public class ParamDescription internal constructor(private val parameter: ClientParamDescription) {

    /** Its name, without the module's prefix. */
    public val name: String
        get() = parameter.name

    /** Its type, such as `"string"`, or `null` when it takes a fixed set instead. */
    public val type: String?
        get() = parameter.type

    /** The values it accepts, when it takes a fixed set. */
    public val values: Array<String>
        get() = parameter.values.toTypedArray()

    /** For a parameter taking a count, the most results a request returns without `apihighlimits`. */
    public val limit: Int?
        get() = parameter.limit

    /** The most an account with `apihighlimits` may ask for. */
    public val highLimit: Int?
        get() = parameter.highLimit

    /** Whether the module refuses a request without it. */
    public val required: Boolean
        get() = parameter.required

    /** Whether it accepts several values joined by a pipe. */
    public val multiValued: Boolean
        get() = parameter.multiValued

    /** What the wiki uses when it is not sent. */
    public val default: String?
        get() = parameter.default

    /** Whether the wiki has announced it is going away. */
    public val deprecated: Boolean
        get() = parameter.deprecated

    /** Values still accepted but announced as going away. */
    public val deprecatedValues: Array<String>
        get() = parameter.deprecatedValues.toTypedArray()

    /** Whether the value is a credential, which must never reach a URL or a log. */
    public val sensitive: Boolean
        get() = parameter.sensitive

    /** For a multivalued parameter, the most values this account may join in one request. */
    public val valueLimit: Int?
        get() = parameter.valueLimit

    /** For a multivalued parameter, the most values an account with `apihighlimits` may join. */
    public val highValueLimit: Int?
        get() = parameter.highValueLimit

    /** Values accepted but marked internal or unstable, which may change without notice. */
    public val internalValues: Array<String>
        get() = parameter.internalValues.toTypedArray()
}
