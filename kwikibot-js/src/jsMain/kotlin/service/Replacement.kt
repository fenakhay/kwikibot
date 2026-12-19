import kotlin.js.RegExp

/** One search and replace within a fix. */
@JsExport
public external interface Replacement {
    /** What to look for. Its `i` and `m` flags apply; `s` and `y` are refused. */
    public val pattern: RegExp

    /** What to put in its place, taken as it is: `$1` in it is a dollar sign and a one. */
    public val replacement: String
}
