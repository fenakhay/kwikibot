package com.fenakhay.kwikibot.bot

/**
 * What is wrong with one of a set of [CommonOptions], as [CommonOptionsDraft.problems] reports it: which
 * option, what kind of problem, and a [message] for a person that names no command-line flag, so a form can
 * show it beside the field.
 *
 * @property option the option that cannot be set as it is.
 * @property kind whether it needs another option or has a value it cannot take.
 * @property needs the options it needs set, for [Kind.NEEDS_ANOTHER]; empty otherwise.
 * @property message the problem in plain words: "Resuming needs a state directory."
 */
public class OptionProblem
internal constructor(
    public val option: CommonOption,
    public val kind: Kind,
    public val needs: Set<CommonOption>,
    public val message: String,
) {
    /** The kinds of problem an option can have. More may be added, so a `when` over them needs an `else`. */
    public enum class Kind {
        /** It is set but needs others set too, as resuming needs a state directory. */
        NEEDS_ANOTHER,

        /** Its value is one it cannot take, as a limit of no pages. */
        BAD_VALUE,
    }

    /** [option], [kind] and [message]. */
    override fun toString(): String = "$option ($kind): $message"
}
