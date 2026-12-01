package com.fenakhay.kwikibot.cli

internal actual fun runProcess(command: List<String>): Int =
    ProcessBuilder(command).inheritIO().start().waitFor()
