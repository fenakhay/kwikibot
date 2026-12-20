package com.fenakhay.kwikibot.cli

@NotCoverable("starts another program and waits for it, which no test does")
internal actual fun runProcess(command: List<String>): Int =
    ProcessBuilder(command).inheritIO().start().waitFor()
