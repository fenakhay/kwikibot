package com.fenakhay.kwikibot.scripting

import kotlin.script.experimental.api.ScriptEvaluationConfiguration

/** How a bot script is run: with nothing beyond its arguments. */
public object BotScriptEvaluation : ScriptEvaluationConfiguration() {
    private fun readResolve(): Any = BotScriptEvaluation
}
