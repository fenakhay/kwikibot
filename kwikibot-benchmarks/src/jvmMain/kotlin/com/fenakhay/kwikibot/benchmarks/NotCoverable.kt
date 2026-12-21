package com.fenakhay.kwikibot.benchmarks

/**
 * Marks a function no test can run, or run to its end, and says why in [reason]. The coverage report leaves
 * out what carries it, so it goes on the smallest function that holds what cannot be reached and on nothing a
 * test could cover.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
internal annotation class NotCoverable(val reason: String)
