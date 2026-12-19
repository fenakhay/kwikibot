package com.fenakhay.kwikibot.fleet

/**
 * One run, as a fleet sees it.
 *
 * @param id what the fleet calls it.
 * @param botId whose it is.
 * @param status where it has got to.
 * @param expected how many items it said it had to do.
 * @param seen how many pages it has handled.
 * @param saved how many of them it saved.
 * @param stoppedBecause why it stopped before doing everything, if it did.
 * @param failure what went wrong, if something did.
 */
public data class RunView(
    val id: Long,
    val botId: String,
    val status: RunStatus,
    val expected: Int = 0,
    val seen: Int = 0,
    val saved: Int = 0,
    val stoppedBecause: String? = null,
    val failure: String? = null,
)
