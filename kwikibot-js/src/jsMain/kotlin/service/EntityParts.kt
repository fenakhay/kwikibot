import com.fenakhay.kwikibot.wikibase.entity.LanguageValue as ParsedLanguageValue
import com.fenakhay.kwikibot.wikibase.entity.SiteLink as ParsedSiteLink
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.value.Statement

/** [value] as the facade reports it. */
internal fun languageValueOf(value: ParsedLanguageValue): LanguageValue =
    LanguageValue(value.language, value.value)

/** This value as the library's own. */
internal fun LanguageValue.parsed() = ParsedLanguageValue(language, value)

/** [link] as the facade reports it. */
internal fun entitySiteLinkOf(link: ParsedSiteLink): EntitySiteLink =
    EntitySiteLink(link.site, link.title, link.badges.map { it.value }.toTypedArray())

/** This link as the library's own. */
internal fun EntitySiteLink.parsed(): ParsedSiteLink = ParsedSiteLink(site, title, badges.map(::EntityId))

/** [statements] by property id, as a table. */
internal fun claimsByProperty(statements: Map<EntityId, List<Statement>>): Record<String, Array<Claim>> =
    statements.entries
        .associate { [property, claims] -> property.value to claims }
        .toRecord { claims -> claims.map(::Claim).toTypedArray() }

/** [statements], a table by property, as the library's own. */
internal fun statementsOf(statements: Record<String, Array<Claim>>): Map<EntityId, List<Statement>> =
    statements.toMap().entries.associate { [property, claims] ->
        EntityId(property) to claims.map { it.statement }
    }
