package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.net.metrics.Metrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

/**
 * Counts [fleet]'s runs into this registry, from what its [Fleet.events] say, for as long as the job this
 * returns, launched in [scope], lasts:
 * - `kwikibot_runs_total{bot,status}`, each run that ended, by its bot and by `done`, `failed`, `cancelled`
 *   or `declined`;
 * - `kwikibot_runs_running{bot}`, a gauge of each bot's runs being worked on or waiting for an answer, which
 *   starts at 0 for every bot.
 *
 * It is listening by the time this returns, so a run started next is counted. One started before it is not,
 * nor what a fleet's events leave out when they come faster than they are read.
 */
public fun Metrics.observe(fleet: Fleet, scope: CoroutineScope): Job {
    fleet.registry.all.forEach { adjust(RUNNING, "bot" to it.id, by = 0.0) }
    return scope.launch(start = CoroutineStart.UNDISPATCHED) {
        val started = mutableSetOf<Long>()
        fleet.events.filterIsInstance<FleetEvent.Changed>().collect { event ->
            val bot = "bot" to event.botId
            when {
                event.status.isFinished -> {
                    if (started.remove(event.runId)) adjust(RUNNING, bot, by = -1.0)
                    count(RUNS, bot, "status" to event.status.name.lowercase())
                }
                started.add(event.runId) -> adjust(RUNNING, bot, by = 1.0)
            }
        }
    }
}

private const val RUNNING = "kwikibot_runs_running"
private const val RUNS = "kwikibot_runs_total"
