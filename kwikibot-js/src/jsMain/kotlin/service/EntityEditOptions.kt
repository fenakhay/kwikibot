/**
 * The parts of an entity an edit sets. Everything is optional and what is left out is left alone, because
 * `wbeditentity` merges, unless [clear] says otherwise.
 */
@JsExport
public external interface EntityEditOptions {
    /** Labels to set, by language code. */
    public val labels: Record<String, String>?

    /** Descriptions to set, by language code. */
    public val descriptions: Record<String, String>?

    /** Aliases to set, by language code. Replaces the language entirely. */
    public val aliases: Record<String, Array<String>>?

    /** Sitelinks to set, by wiki database name. */
    public val siteLinks: Record<String, EntitySiteLink>?

    /** Statements to add or replace, by property. */
    public val statements: Record<String, Array<Claim>>?

    /** The edit summary. Wikibase prepends its own to it. */
    public val summary: String?

    /** Whether to flag the edit as a bot's; `true` unless given. */
    public val bot: Boolean?

    /** The revision the edit was computed from, so the repository can detect a conflict. */
    public val baseRevision: Double?

    /** Replace the entity with what this edit sets, deleting everything else on it. `false` unless given. */
    public val clear: Boolean?

    /** A lexeme's lemmas to set, by language code. Only a lexeme has them, and a blank one rejects. */
    public val lemmas: Record<String, String>?

    /** The item for the language a lexeme's word belongs to, such as `"Q1860"`. Only a lexeme has one. */
    public val lexemeLanguage: String?

    /** The item for a lexeme's part of speech, such as `"Q1084"`. Only a lexeme has one. */
    public val lexicalCategory: String?
}
