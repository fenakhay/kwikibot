package com.fenakhay.kwikibot.client.model

import kotlin.time.Instant

/**
 * One page of an XML dump, with the one revision the dump carries.
 *
 * @param title the full title, with its namespace prefix.
 * @param namespace the namespace number, since a dump records the number and not the name.
 * @param pageId the wiki's id for the page.
 * @param revisionId the revision this text came from.
 * @param text the wikitext, as of that revision.
 * @param timestamp when the revision was made.
 * @param contributor who made it, absent where the dump withheld it.
 * @param comment the edit summary.
 * @param isRedirect whether the page is a redirect.
 * @param redirectTarget the page a redirect points to, as the dump names it, or `null` for a page that is not
 *   one.
 * @param model the revision's content model, such as `wikitext`, or `null` where the dump does not say.
 * @param format the serialisation of its content, such as `text/x-wiki`, or `null` where the dump does not
 *   say.
 * @param isMinor whether the edit was marked minor.
 * @param parentId the revision this one was made on, or `null` for a page's first revision.
 * @param sha1 the base-36 SHA-1 of the content, as the dump gives it.
 * @param contributorId the contributor's user id, or `null` for an IP edit or one whose contributor is
 *   hidden.
 * @param isTextDeleted whether the text has been deleted or suppressed, in which case [text] is empty.
 * @param isCommentDeleted whether the edit summary has been deleted or suppressed, in which case [comment] is
 *   empty.
 * @param isContributorDeleted whether the contributor has been hidden, in which case [contributor] is `null`.
 */
public data class DumpPage(
    val title: String,
    val namespace: Int,
    val pageId: Long,
    val revisionId: Long,
    val text: String,
    val timestamp: Instant? = null,
    val contributor: String? = null,
    val comment: String? = null,
    val isRedirect: Boolean = false,
    val redirectTarget: String? = null,
    val model: String? = null,
    val format: String? = null,
    val isMinor: Boolean = false,
    val parentId: Long? = null,
    val sha1: String? = null,
    val contributorId: Long? = null,
    val isTextDeleted: Boolean = false,
    val isCommentDeleted: Boolean = false,
    val isContributorDeleted: Boolean = false,
) {

    /** The constructor of kwikibot 1.4, kept for code compiled against it. */
    @Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
    public constructor(
        title: String,
        namespace: Int,
        pageId: Long,
        revisionId: Long,
        text: String,
        timestamp: Instant? = null,
        contributor: String? = null,
        comment: String? = null,
        isRedirect: Boolean = false,
        redirectTarget: String? = null,
    ) : this(
        title,
        namespace,
        pageId,
        revisionId,
        text,
        timestamp,
        contributor,
        comment,
        isRedirect,
        redirectTarget,
        model = null,
    )

    /** The `copy` of kwikibot 1.4, kept for code compiled against it. */
    @Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
    public fun copy(
        title: String = this.title,
        namespace: Int = this.namespace,
        pageId: Long = this.pageId,
        revisionId: Long = this.revisionId,
        text: String = this.text,
        timestamp: Instant? = this.timestamp,
        contributor: String? = this.contributor,
        comment: String? = this.comment,
        isRedirect: Boolean = this.isRedirect,
        redirectTarget: String? = this.redirectTarget,
    ): DumpPage =
        copy(
            title = title,
            namespace = namespace,
            pageId = pageId,
            revisionId = revisionId,
            text = text,
            timestamp = timestamp,
            contributor = contributor,
            comment = comment,
            isRedirect = isRedirect,
            redirectTarget = redirectTarget,
            model = model,
        )

    /** Whether this page is in one of [namespaces]. Every namespace matches an empty set. */
    public fun inNamespaces(namespaces: Set<Int>): Boolean = namespaces.isEmpty() || namespace in namespaces
}
