package com.fenakhay.kwikibot.net.transport

/**
 * A write a [BeforeWrite] check refused before it was sent, for [reason]: the wiki never heard of [request].
 */
public class WriteWithheld(
    public val request: ApiRequest,
    public val reason: String,
) : IllegalStateException("action=${request.action} was not sent: $reason")
