import com.fenakhay.kwikibot.fleet.Schedule as ClientSchedule
import kotlin.js.Date

/** When `serve` runs a bot. */
@JsExport
public class Schedule internal constructor(internal val schedule: ClientSchedule) {

    /** The first firing after [after]. */
    public fun next(after: Date): Date = dateOf(schedule.next(instantOf(after)))
}
