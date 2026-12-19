package com.fenakhay.kwikibot.client.service

/**
 * What [PageService.expandTexts] made of one text.
 *
 * @param text the expanded wikitext.
 * @param categories the categories the text would put a page in, without their namespace prefix; empty when
 *   they were not asked for.
 */
public data class ExpandedText(val text: String, val categories: List<String> = emptyList())
