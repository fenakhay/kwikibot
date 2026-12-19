package com.fenakhay.kwikibot.fleet

/** Something a host may want to show as it happens. */
public sealed interface FleetEvent {
    /** Which run it is about. */
    public val runId: Long

    /** Which bot's run that is. */
    public val botId: String

    /** A run said something. */
    public data class Said(
        override val runId: Long,
        override val botId: String,
        /** The phases the run is in, outermost first. */
        val steps: List<String>,
        /** What it said. */
        val message: String,
        /** How much it matters. */
        val level: RunContext.Level,
    ) : FleetEvent

    /** A run changed status. */
    public data class Changed(
        override val runId: Long,
        override val botId: String,
        /** Where it has got to. */
        val status: RunStatus,
    ) : FleetEvent
}
