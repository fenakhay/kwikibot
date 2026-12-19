package com.fenakhay.kwikibot.examples.compounds

/** What the transform did, or why it declined to do anything. */
public data class TransformResult(
    /** The page text after the transform, unchanged when nothing was done. */
    val text: String,
    /** Whether anything changed, and if not, whether that was deliberate. */
    val status: Status,
    /** Why the page was skipped, empty when it was not. */
    val reason: String = "",
    /** The terms added, which the edit summary names. */
    val added: List<String> = emptyList(),
    /** Which rules fired, so a run can report what it actually did. */
    val rules: Set<Rule> = emptySet(),
) {
    /** What became of the page. */
    public enum class Status {
        /** The text was changed and is worth saving. */
        CHANGED,

        /** The transform ran and produced what was already there. */
        UNCHANGED,

        /** The transform declined to run, for the reason given. */
        SKIPPED,
    }

    /** The things the transform is allowed to do. */
    public enum class Rule {
        /** Added terms to a list that was already there. */
        ADD_DERIVED_TERMS,

        /** Created the derived-terms section, because the entry had none. */
        CREATE_SECTION,

        /** Rewrote the list into the shape the entry's other sections use. */
        NORMALIZE_CONTAINER,
    }

    /** Whether there is an edit to save. */
    public val changed: Boolean
        get() = status == Status.CHANGED
}
