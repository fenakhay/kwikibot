package com.fenakhay.kwikibot.testkit

import com.fenakhay.kwikibot.client.service.UserService
import com.fenakhay.kwikibot.model.edit.Expiry
import com.fenakhay.kwikibot.model.title.Namespace
import com.fenakhay.kwikibot.model.user.BlockRecord
import com.fenakhay.kwikibot.model.user.Contribution
import com.fenakhay.kwikibot.model.user.UserInfo
import com.fenakhay.kwikibot.protocol.decode.OptionSet
import kotlin.concurrent.Volatile
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * The account a [FakeWiki] is logged in as, and whether its talk page has a message waiting, for testing a
 * bot that stops for one: `FakeWiki(pages, users = FakeUserService())`.
 *
 * [current] and [hasNewMessages] answer from what the test set. Everything else throws, as [FakeWiki] does
 * for a service it was not given, since an empty answer would let a test pass while the bot did nothing.
 *
 * @param account who [current] says is logged in.
 * @param newMessages whether the talk page has a message the account has not seen, which a test may change
 *   while a run goes on.
 */
public class FakeUserService(
    public val account: UserInfo = UserInfo(name = "TestBot", id = 1, groups = listOf("bot")),
    @Volatile public var newMessages: Boolean = false,
) : UserService {

    override suspend fun current(): UserInfo = account

    override suspend fun hasNewMessages(): Boolean = newMessages

    override suspend fun info(names: Collection<String>): Map<String, UserInfo> = refuse("info")

    override fun contributions(
        user: String,
        namespaces: Set<Namespace>,
        start: Instant?,
        end: Instant?,
        show: OptionSet,
        tag: String?,
        limit: Int?,
    ): Flow<Contribution> = refuse("contributions")

    override suspend fun block(
        user: String,
        reason: String,
        expiry: Expiry,
        anonymousOnly: Boolean,
        preventAccountCreation: Boolean,
        autoBlock: Boolean,
    ): Unit = refuse("block")

    override suspend fun unblock(user: String, reason: String): Unit = refuse("unblock")

    override fun blocks(
        users: Collection<String>,
        show: OptionSet,
        start: Instant?,
        end: Instant?,
        limit: Int?,
    ): Flow<BlockRecord> = refuse("blocks")

    override fun allUsers(
        from: String?,
        to: String?,
        prefix: String?,
        group: Set<String>,
        withEditsOnly: Boolean,
        excludeTemporary: Boolean,
        limit: Int?,
    ): Flow<UserInfo> = refuse("allUsers")

    override suspend fun changeRights(
        user: String,
        add: Set<String>,
        remove: Set<String>,
        reason: String,
        expiry: String?,
    ): Unit = refuse("changeRights")

    private fun refuse(what: String): Nothing =
        throw NotImplementedError(
            "FakeUserService does not implement $what. Use a real UserService on a MockTransport for it."
        )
}
