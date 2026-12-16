package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.client.Wiki

/**
 * A stop policy on this account's talk page: the run stops when a message is waiting there. Usually joined
 * with a stop page, `StopPolicy.allOf(stopPage(), stopOnMessages())`; see [StopPolicy.newMessages].
 */
public fun Wiki.stopOnMessages(): StopPolicy = StopPolicy.newMessages(users)
