package com.fenakhay.kwikibot.fleet

/** The bots a fleet knows about. */
public class BotRegistry(bots: List<Bot>) {

    private val byId = bots.associateBy { it.id }

    init {
        val repeated = bots.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(repeated.isEmpty()) { "two bots share an id: $repeated" }
    }

    /** Every bot, in the order they were given. */
    public val all: List<Bot> = bots

    /** One bot, or `null` if there is none by that id. */
    public fun find(id: String): Bot? = byId[id]

    /** One bot, or a failure naming the ones there are. */
    public fun get(id: String): Bot =
        find(id) ?: error("there is no bot '$id'; there are: ${byId.keys.sorted()}")
}
