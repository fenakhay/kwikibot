package com.fenakhay.kwikibot.client

import com.fenakhay.kwikibot.client.internal.ParserSettings
import com.fenakhay.kwikibot.client.service.ExtensionService
import com.fenakhay.kwikibot.client.service.FileService
import com.fenakhay.kwikibot.client.service.ListService
import com.fenakhay.kwikibot.client.service.LogService
import com.fenakhay.kwikibot.client.service.MetaService
import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.client.service.ProofreadService
import com.fenakhay.kwikibot.client.service.RenderService
import com.fenakhay.kwikibot.client.service.RevisionService
import com.fenakhay.kwikibot.client.service.UserService
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.PageRef
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.InterwikiMap
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.model.title.Title
import com.fenakhay.kwikibot.net.auth.Identity
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.ParamInfo
import com.fenakhay.kwikibot.protocol.SiteInfo
import com.fenakhay.kwikibot.wikitext.ParseOptions
import com.fenakhay.kwikibot.wikitext.TitleRules
import kotlin.time.Duration

/**
 * One wiki, ready to be worked with.
 *
 * Services hang off this handle — `wiki.pages`, `wiki.lists` — rather than being methods on it, so each stays
 * small and independently testable, and so IDE completion offers a short list instead of the sixty methods a
 * single site object accumulates.
 *
 * A `Wiki` is cheap to pass around and safe to share between coroutines.
 */
public interface Wiki {

    /** The wiki's database name, `enwiktionary`. */
    public val id: WikiId

    /** What the wiki says about itself: namespaces, interwiki prefixes, version. */
    public val info: SiteInfo

    /** Who the wiki thinks we are. */
    public val identity: Identity

    /** Reading and writing pages. */
    public val pages: PageService

    /** Listing pages: categories, backlinks, transclusions, search, special pages. */
    public val lists: ListService

    /** Page histories, revisions by id, and the diffs between them. */
    public val revisions: RevisionService

    /** Accounts: their rights, their blocks and their edits. */
    public val users: UserService

    /** What has happened on the wiki: its logs and its recent changes. */
    public val logs: LogService

    /** Files: what is known about them, where they are used, and how to add one. */
    public val files: FileService

    /** What a wiki can do only because an extension is installed. */
    public val extensions: ExtensionService

    /** Wikisource's scanned pages. Needs the ProofreadPage extension. */
    public val proofread: ProofreadService

    /**
     * The wiki's own view of a page: what it renders, and what it resolves to.
     *
     * Named apart from [parse], which parses a title rather than wikitext.
     */
    public val renderer: RenderService

    /** What the wiki says about itself: its messages, its magic words, its counters. */
    public val meta: MetaService

    /**
     * What this wiki says its own API accepts.
     *
     * Worth asking rather than assuming: a query limit is 50 for one account and 500 for another, and
     * parameters come and go between MediaWiki versions.
     */
    public val paramInfo: ParamInfo

    /**
     * Resolves a raw title against this wiki's namespaces and interwiki prefixes.
     *
     * @throws WikiError.Page.BadTitle if the title is not one MediaWiki would accept.
     * @throws WikiError.Page.OffWiki if it names a page on another project — the check that stops a bot from
     *   editing the wrong wiki.
     */
    public fun ref(raw: String, defaultNamespace: Namespace = Namespace.MAIN): PageRef =
        when (val title = Title.parse(raw, namespaces, interwiki, defaultNamespace)) {
            is Title.Local -> PageRef(id, title)
            is Title.Interwiki -> throw WikiError.Page.OffWiki(title)
            is Title.Invalid -> throw WikiError.Page.BadTitle(title)
        }

    /** Resolves a raw title, returning the parse result instead of throwing. */
    public fun parse(raw: String, defaultNamespace: Namespace = Namespace.MAIN): Title =
        Title.parse(raw, namespaces, interwiki, defaultNamespace)

    /** A reference to a page that is already known to be local. */
    public fun ref(title: Title.Local): PageRef = PageRef(id, title)

    /** This wiki's namespaces. */
    public val namespaces: NamespaceMap
        get() = info.namespaces

    /** This wiki's interwiki prefixes. */
    public val interwiki: InterwikiMap
        get() = info.interwiki

    /** The transport, for actions this library does not model yet. */
    public val transport: MediaWikiTransport

    /** The token cache backing every write. */
    public val tokens: TokenStore

    /**
     * How this wiki's wikitext parses: its extension tags, URL schemes and File namespace names, and whether
     * it converts between scripts. Pass it to `Wikitext.parse` to read a page as this wiki reads it.
     *
     * A wiki opened through a client asks once and keeps the answer.
     */
    public suspend fun parseOptions(): ParseOptions = ParserSettings.read(transport).options

    /**
     * How this wiki names pages: its namespace names, which namespaces keep case, its parser functions and
     * variables. Pass it to `Template.key` or `Markup.templates` to tell templates apart as this wiki does.
     *
     * A wiki opened through a client asks once and keeps the answer.
     */
    public suspend fun titleRules(): TitleRules = ParserSettings.read(transport).rules

    /**
     * Keeps this client's requests of [action] to this wiki at least [spacing] apart, for an action the wiki
     * limits more than the client knows, such as `delete` or `move`. [action] is the API module's name; a
     * Wikibase write counts as `edit`. Of two spacings for one action the longer holds, and the client shares
     * it with every wiki it opens on the same site.
     *
     * A wiki that sends no requests, such as a fake one, takes it and does nothing with it.
     */
    public suspend fun pace(action: String, spacing: Duration) {}
}
