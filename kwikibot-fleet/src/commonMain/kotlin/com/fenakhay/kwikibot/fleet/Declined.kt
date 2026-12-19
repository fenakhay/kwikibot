package com.fenakhay.kwikibot.fleet

/**
 * Thrown by a bot whose question was answered no.
 *
 * Its own kind, because a refusal is a decision somebody made, and reads as one rather than as a failure.
 */
public class Declined(message: String) : Exception(message)
