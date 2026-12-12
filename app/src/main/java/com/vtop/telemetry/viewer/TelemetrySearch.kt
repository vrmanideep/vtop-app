package com.vtop.telemetry.viewer

import com.vtop.telemetry.model.TelemetryEvent

/**
 * Full-text search for telemetry events.
 */
object TelemetrySearch {

    @Suppress("SENSELESS_COMPARISON")
    fun search(
        events: List<TelemetryEvent>,
        query: String
    ): List<TelemetryEvent> {

        val q = query.trim()

        if (q.isEmpty())
            return events

        val lower = q.lowercase()

        return events.filter { event ->

            val msg = event.message.orEmpty()
            val tag = event.tag.orEmpty()
            val modName = event.module?.name.orEmpty()
            val lvlName = event.level?.name.orEmpty()
            val threadName = event.thread.orEmpty()
            val pidStr = event.pid?.toString().orEmpty()
            val metaMap = event.metadata.orEmpty()

            msg.lowercase().contains(lower) ||

                    tag.lowercase().contains(lower) ||

                    modName.lowercase().contains(lower) ||

                    lvlName.lowercase().contains(lower) ||

                    threadName.lowercase().contains(lower) ||

                    pidStr.contains(lower) ||

                    metaMap.any { (key, value) ->

                        key.orEmpty().lowercase().contains(lower) ||

                                value?.toString()
                                    ?.lowercase()
                                    ?.contains(lower) == true
                    }
        }
    }

    fun filterAndSearch(
        events: List<TelemetryEvent>,
        filter: TelemetryFilter,
        query: String
    ): List<TelemetryEvent> {

        return search(
            filter.apply(events),
            query
        )
    }
}