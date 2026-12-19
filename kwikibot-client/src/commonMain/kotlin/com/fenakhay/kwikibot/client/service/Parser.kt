package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.wire.MediaWikiParameter

/** One of the parsers a wiki can render with, named as `action=parse` names it. */
@MediaWikiParameter("parse", "parser")
public enum class Parser(internal val apiValue: String) {
    /** The parser MediaWiki has always had. */
    LEGACY("legacy"),

    /** Parsoid, which Wikimedia is moving its wikis to. */
    PARSOID("parsoid"),
}
