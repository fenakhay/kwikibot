import com.fenakhay.kwikibot.bindings.common.argumentName
import com.fenakhay.kwikibot.fleet.FleetEvent as ClientFleetEvent

/** Something a fleet did: a run said a line, or changed status. */
@JsExport
public class FleetEvent internal constructor(private val event: ClientFleetEvent) {

    /** Which run it is about. */
    public val run: Double
        get() = event.runId.toDouble()

    /** Whose run that is. */
    public val bot: String
        get() = event.botId

    /** What the run said, or `null` for a change of status. */
    public val message: String?
        get() = (event as? ClientFleetEvent.Said)?.message

    /** What the run's status became, or `null` for something said. */
    public val status: RunStatus?
        get() = (event as? ClientFleetEvent.Changed)?.status?.name?.lowercase().unsafeCast<RunStatus?>()

    /** `"said"` for a line, `"changed"` for a change of status. */
    public val kind: FleetEventKind
        get() =
            when (event) {
                is ClientFleetEvent.Said -> "said"
                is ClientFleetEvent.Changed -> "changed"
            }.unsafeCast<FleetEventKind>()

    /** The phases the run was in when it said this, outermost first, or `null` for a change of status. */
    public val steps: Array<String>?
        get() = (event as? ClientFleetEvent.Said)?.steps?.toTypedArray()

    /**
     * How much what the run said matters, `"info"`, `"saved"`, `"skipped"` or `"error"`, or `null` for a
     * change of status.
     */
    public val level: RunLevel?
        get() = (event as? ClientFleetEvent.Said)?.level?.argumentName().unsafeCast<RunLevel?>()
}
