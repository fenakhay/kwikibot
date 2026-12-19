package com.fenakhay.kwikibot.client.model

/** How long each count covers. */
public enum class PageviewGranularity(internal val segment: String) {
    /** An hour each. Only a whole project is counted by the hour. */
    HOURLY("hourly"),

    /** A day each, in UTC. */
    DAILY("daily"),

    /** A calendar month each, in UTC. */
    MONTHLY("monthly"),
}
