import com.fenakhay.kwikibot.wikitext.ops.Section as ParsedSection

/** A section: its heading, what is directly under it, and the sections nested under it. */
@JsExport
public class Section internal constructor(internal val section: ParsedSection) {

    /** The heading text, trimmed, or `null` for the lead. */
    public val title: String?
        get() = section.title

    /** The heading level, from 1 to 6, or 0 for the lead. */
    public val level: Int
        get() = section.level

    /** What is directly under the heading, before any subsection. */
    public val content: Wikitext
        get() = Wikitext(section.content)

    /** The sections nested directly under this one. */
    public val subsections: Array<Section>
        get() = section.subsections.map(::Section).toTypedArray()

    /** The first section under this one, at any depth, headed [title], and at [level] when one is given. */
    public fun find(title: String, level: Int? = null): Section? = section.find(title, level)?.let(::Section)

    /** This section with what is directly under its heading replaced by [content]. */
    public fun withContent(content: Wikitext): Section = Section(section.withContent(content.markup))

    /** The heading that opened this section, or `null` for the lead. */
    public val heading: Heading?
        get() = section.heading?.let(::Heading)

    /** The nodes directly under the heading, before any subsection. */
    public val nodes: Array<Node>
        get() = section.nodes.map(::Node).toTypedArray()

    /** This section and every section nested inside it, depth first. */
    public fun all(): Array<Section> = section.all().map(::Section).toList().toTypedArray()

    /** The sections directly under this one headed [title]. */
    public fun children(title: String): Array<Section> = section.children(title).map(::Section).toTypedArray()

    /** This section with [subsection] added at the end. */
    public fun withSubsection(subsection: Section): Section =
        Section(section.withSubsection(subsection.section))

    /** This section with [subsection] added at [index] among its direct children. Throws outside them. */
    public fun withSubsectionAt(index: Int, subsection: Section): Section =
        Section(section.withSubsectionAt(index, subsection.section))

    /** This section with [target] replaced by [replacement] wherever it is nested. */
    public fun replace(target: Section, replacement: Section): Section =
        Section(section.replace(target.section, replacement.section))

    /** The section as wikitext, heading and subsections included. */
    override fun toString(): String = section.serialize()
}
