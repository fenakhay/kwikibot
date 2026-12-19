package com.fenakhay.kwikibot.bot

/**
 * One of the [CommonOptions], named for a form or a message, with the [flag] that sets it on the command
 * line. More may be added as [CommonOptions] grows, so a `when` over them needs an `else`.
 */
public enum class CommonOption(public val flag: String) {
    /** [CommonOptions.save]. */
    SAVE("--save"),

    /** [CommonOptions.limit]. */
    LIMIT("--limit"),

    /** [CommonOptions.diffLog]. */
    DIFF_LOG("--diff-log"),

    /** [CommonOptions.skipLog]. */
    SKIP_LOG("--skip-log"),

    /** [CommonOptions.stopPage]. */
    STOP_PAGE("--stop-page"),

    /** [CommonOptions.readDelay]. */
    READ_DELAY("--read-delay"),

    /** [CommonOptions.writeDelay]. */
    WRITE_DELAY("--write-delay"),

    /** [CommonOptions.httpConnections]. */
    HTTP_CONNECTIONS("--http-connections"),

    /** [CommonOptions.contact]. */
    CONTACT("--contact"),

    /** [CommonOptions.state]. */
    STATE("--state"),

    /** [CommonOptions.resume]. */
    RESUME("--resume"),

    /** [CommonOptions.trial]. */
    TRIAL("--trial"),

    /** [CommonOptions.stateVersion]. */
    STATE_VERSION("--state-version"),

    /** [CommonOptions.retryFailures]. */
    RETRY_FAILURES("--retry-failures"),

    /** [CommonOptions.report]. */
    REPORT("--report"),

    /** [CommonOptions.reportFormat]. */
    REPORT_FORMAT("--report-format"),

    /** [CommonOptions.ask]. */
    ASK("--ask"),

    /** [CommonOptions.guards]. */
    GUARDS("--guard"),

    /** [CommonOptions.progress], which `--no-progress` turns off. */
    PROGRESS("--no-progress"),

    /** [CommonOptions.stopOnMessage]. */
    STOP_ON_MESSAGE("--stop-on-message"),

    /** [CommonOptions.skipEditedWithin]. */
    SKIP_EDITED_WITHIN("--skip-edited-within"),

    /** [CommonOptions.skipLastEditors]. */
    SKIP_LAST_EDITORS("--skip-last-editor"),
}
