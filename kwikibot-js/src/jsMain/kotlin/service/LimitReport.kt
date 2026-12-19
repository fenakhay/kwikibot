import com.fenakhay.kwikibot.model.render.LimitReport as ClientLimitReport

/** How much of each parser limit a parse used. */
@JsExport
public class LimitReport internal constructor(private val report: ClientLimitReport) {

    /**
     * Every row of the report by name, such as `limitreport-expensivefunctioncount`, each with its values in
     * order: for a limit, what the parse used and then the limit.
     */
    public val entries: Record<String, Array<String>>
        get() = report.entries.toRecord { it.toTypedArray() }

    /** How long Lua ran, in milliseconds, or `null` when no module did. */
    public val luaTime: Double?
        get() = report.luaTime?.inWholeMilliseconds?.toDouble()

    /** How much memory Lua took at most, in bytes, or `null` when no module ran. */
    public val luaMemory: Double?
        get() = report.luaMemory?.toDouble()

    /** How many expensive parser functions the parse called, or `null`. */
    public val expensiveFunctions: Int?
        get() = report.expensiveFunctions
}
