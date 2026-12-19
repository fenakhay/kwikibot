package com.fenakhay.kwikibot.client.model

/** Who did the reading. */
public enum class PageviewAgent(internal val segment: String) {
    /** Everyone and everything, people and programs alike. */
    ALL_AGENTS("all-agents"),

    /** People, or what Wikimedia could not tell from people. Usually the number wanted. */
    USER("user"),

    /** Crawlers that said they were crawlers. */
    SPIDER("spider"),

    /** Programs Wikimedia recognised as automated without their saying so. */
    AUTOMATED("automated"),
}
