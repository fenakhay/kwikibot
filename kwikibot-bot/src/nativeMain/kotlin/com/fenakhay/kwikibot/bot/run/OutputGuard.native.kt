package com.fenakhay.kwikibot.bot.run

internal actual fun guardOutput(above: (() -> Unit) -> Unit): () -> Unit = guardLogging(above)
