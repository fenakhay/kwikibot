package com.fenakhay.kwikibot.bot.run

/**
 * An edit an [EditGuards] guard stopped.
 *
 * @property guard the guard that stopped it: `shrink`, `blanking`, `categories` or `balance`.
 * @param message why it stopped the edit.
 */
public class GuardTripped(public val guard: String, message: String) :
    IllegalStateException("guard $guard: $message")
