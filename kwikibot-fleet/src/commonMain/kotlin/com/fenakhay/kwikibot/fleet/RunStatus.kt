package com.fenakhay.kwikibot.fleet

/** Where a run has got to. */
public enum class RunStatus {
    /** Waiting for its bot's lane. */
    QUEUED,

    /** Being worked on. */
    RUNNING,

    /** Stopped until somebody answers a question. */
    WAITING,

    /** Its work returned. Check [RunView.stoppedBecause], since it may have stopped before doing it all. */
    DONE,

    /** Stopped by something going wrong. */
    FAILED,

    /** Stopped because somebody asked it to stop. */
    CANCELLED,

    /** Stopped because somebody said no, which is an answer rather than a fault. */
    DECLINED;

    /** Whether the run is over, however it ended. */
    public val isFinished: Boolean
        get() = this == DONE || this == FAILED || this == CANCELLED || this == DECLINED
}
