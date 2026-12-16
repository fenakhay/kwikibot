package com.fenakhay.kwikibot.wikibase

import kotlin.random.Random

/**
 * A batch of edits that [EditGroups](https://editgroups.toolforge.org) on Wikidata tracks as one, so that
 * anyone can review it and undo it whole.
 *
 * EditGroups finds a custom bot's batch by a link at the end of each edit summary, which [tag] adds. Give
 * every edit of one run the same group, and a new run a new one:
 * ```
 * val group = EditGroup.random()
 * wikidata.wikibase().edit(EntityId("Q42")) {
 *     removeLabels = setOf("xx")
 *     summary = group.tag("removing a label in a language that does not exist")
 * }
 * ```
 *
 * The lexeme modules behind [EntityService.addForm], [EntityService.editSense] and the others take no
 * summary, so their edits cannot join a group.
 *
 * @param id the batch's identifier, 4 to 32 lowercase hexadecimal digits, as EditGroups requires of a custom
 *   bot's.
 * @throws IllegalArgumentException for an [id] of another form, which EditGroups would not recognise.
 */
public class EditGroup(public val id: String) {

    init {
        require(ID.matches(id)) { "an edit group's id is 4 to 32 lowercase hexadecimal digits, not '$id'" }
    }

    /** The batch's page on EditGroups, where it is listed and can be undone. */
    public val url: String
        get() = "https://editgroups.toolforge.org/b/CB/$id/"

    /**
     * [summary] with the link EditGroups looks for after it. The link has to read exactly this way: its text
     * `details` and its target this tool path, which is how EditGroups tells a custom bot's batch.
     */
    public fun tag(summary: String): String {
        val link = "([[:toolforge:editgroups/b/CB/$id|details]])"
        return if (summary.isBlank()) link else "$summary $link"
    }

    override fun equals(other: Any?): Boolean = other is EditGroup && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "EditGroup($id)"

    /** Starting a new group. */
    public companion object {
        private val ID = Regex("[0-9a-f]{4,32}")

        private const val RANDOM_BYTES = 6

        /** A new group with a random id of 12 hexadecimal digits, which no other run will have chosen. */
        public fun random(): EditGroup = EditGroup(Random.nextBytes(RANDOM_BYTES).toHexString())
    }
}
