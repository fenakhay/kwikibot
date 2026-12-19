import com.fenakhay.kwikibot.client.Wiki as ClientWiki
import com.fenakhay.kwikibot.wikibase.value.EntityId
import com.fenakhay.kwikibot.wikibase.wikibase

/** The Wikibase entity [id] on [wiki], or `null` when there is none. */
internal suspend fun entityOf(wiki: ClientWiki, id: String): Entity? =
    wiki.wikibase().entity(EntityId(id))?.let(::Entity)
