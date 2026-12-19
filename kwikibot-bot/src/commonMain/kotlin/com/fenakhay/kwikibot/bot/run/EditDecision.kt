package com.fenakhay.kwikibot.bot.run

/** What a person reviewing an edit decided, as [BotRunBuilder.review] answers. */
public sealed interface EditDecision {
    /** Save the edit as it is. */
    public data object Save : EditDecision

    /** Save [edit] in its place: the reviewed one as the person changed it. */
    public class Changed(public val edit: Edit) : EditDecision {
        override fun equals(other: Any?): Boolean = other is Changed && other.edit == edit

        override fun hashCode(): Int = edit.hashCode()

        override fun toString(): String = "Changed(edit=$edit)"
    }

    /** Leave the page as it is and go on to the next. */
    public data object Skip : EditDecision

    /** Save nothing more: the run stops, with [StopReason.POLICY]. */
    public data object Stop : EditDecision
}
