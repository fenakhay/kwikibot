package com.fenakhay.kwikibot.bot.run

import com.fenakhay.kwikibot.client.service.PageService
import com.fenakhay.kwikibot.client.service.UserService
import com.fenakhay.kwikibot.model.page.PageRef
import kotlinx.coroutines.CancellationException

/**
 * The check that decides whether the bot may keep writing.
 *
 * Fail-closed by design: a check that cannot be performed stops the run. A bot that keeps editing because its
 * emergency stop was unreachable is exactly the failure this prevents.
 */
public fun interface StopPolicy {

    /** Returns `true` when the bot may continue. Throwing is treated as "stop". */
    public suspend fun mayContinue(): Boolean

    /**
     * Fails if the policy already says stop, for a bot to call before it starts work.
     *
     * A run checks before every save on its own. This is for the work before a run, such as building a list
     * of pages or reading a dump, that a stopped bot should not do either.
     *
     * @throws IllegalStateException if the bot may not continue, or the policy could not be read.
     */
    public suspend fun check() {
        val allowed = runCatching {
            mayContinue()
        }
            .getOrElse { if (it is CancellationException) throw it else false }
        if (!allowed) throw IllegalStateException("the stop policy says the bot must not run")
    }

    /** The defaults a run uses when a caller sets nothing. */
    public companion object {
        /** No stop check. Only for dry runs and for wikis you own. */
        public val NONE: StopPolicy = StopPolicy { true }

        /**
         * Lets a bot go on only while every one of [policies] does, as when a bot has a limit of its own on
         * top of a stop page. The first to say stop, or to fail, decides.
         *
         * A [page] or a [newMessages] stop that comes more than once is asked once, so a stop page the bot
         * names and the command line names again costs one read and not two.
         */
        public fun allOf(vararg policies: StopPolicy): StopPolicy {
            val asked = mutableSetOf<WikiStop>()
            return AllOf(
                policies
                    .flatMap { if (it is AllOf) it.policies else listOf(it) }
                    .filter { it !is WikiStop || asked.add(it) }
            )
        }

        /**
         * Stops when a page on the wiki says anything other than `false`.
         *
         * The convention `User:MyBot/Stop` uses: an administrator empties or edits that page and the bot
         * halts within one edit. Read fresh every time, never from a response cache, which may be hours old.
         */
        public fun page(pages: PageService, ref: PageRef): StopPolicy = PageStop(pages, ref)

        /**
         * Stops when the bot's account has a talk-page message it has not seen, as many wikis' bot policies
         * ask: a message is how most people tell an operator something is wrong, and a bot that keeps editing
         * past one is a bot that gets blocked.
         *
         * Any new message counts, a newsletter's delivery as much as a complaint. Reading the talk page as
         * the bot's account, or `action=clearhasmsg`, clears it so the bot can run again; reading it as the
         * operator's own account does not. Asked fresh before every save, like [page], which costs one read
         * per edit.
         */
        public fun newMessages(users: UserService): StopPolicy = MessageStop(users)
    }
}

/** A stop that asks the wiki, which two policies asking it the same thing need ask only once. */
private sealed interface WikiStop : StopPolicy

/** What [StopPolicy.allOf] gives: every one of [policies] has to allow. */
private class AllOf(val policies: List<StopPolicy>) : StopPolicy {
    override suspend fun mayContinue(): Boolean = policies.all { it.mayContinue() }
}

/** What [StopPolicy.page] gives. Two of them on one page of one wiki are equal. */
private data class PageStop(val pages: PageService, val ref: PageRef) : WikiStop {
    override suspend fun mayContinue(): Boolean =
        pages.freshContents(listOf(ref))[ref]?.let { it.text.trim() }.equals("false", ignoreCase = true)
}

/** What [StopPolicy.newMessages] gives. Two of them on one account's messages are equal. */
private data class MessageStop(val users: UserService) : WikiStop {
    override suspend fun mayContinue(): Boolean {
        val waiting = users.hasNewMessages()
        if (waiting) log.warn { "the bot's talk page has a new message, so the run stops" }
        return !waiting
    }
}
