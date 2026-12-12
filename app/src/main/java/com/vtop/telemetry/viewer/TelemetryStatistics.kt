package com.vtop.telemetry.viewer

import com.vtop.telemetry.model.TelemetryEvent
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.model.TelemetryStatus

/**
 * Statistics for one telemetry session.
 */
data class TelemetryStatistics(

    val totalEvents: Int,

    val debugCount: Int,

    val infoCount: Int,

    val successCount: Int,

    val warningCount: Int,

    val errorCount: Int,

    val moduleCounts: Map<TelemetryModule, Int>,

    val firstTimestamp: Long?,

    val lastTimestamp: Long?
) {

    val durationMillis: Long
        get() =
            if (firstTimestamp != null && lastTimestamp != null)
                lastTimestamp - firstTimestamp
            else
                0L

    companion object {

        @Suppress("SENSELESS_COMPARISON")
        fun from(
            events: List<TelemetryEvent>
        ): TelemetryStatistics {

            val moduleMap =
                mutableMapOf<TelemetryModule, Int>()

            events.forEach {

                val mod = it.module ?: return@forEach
                moduleMap[mod] =
                    (moduleMap[mod] ?: 0) + 1
            }

            val validTimestamps =
                events.mapNotNull {
                    val ts: Long? = it.timestamp
                    ts
                }

            return TelemetryStatistics(

                totalEvents = events.size,

                debugCount =
                    events.count {
                        it.level == TelemetryStatus.DEBUG
                    },

                infoCount =
                    events.count {
                        it.level == TelemetryStatus.INFO
                    },

                successCount =
                    events.count {
                        it.level == TelemetryStatus.SUCCESS
                    },

                warningCount =
                    events.count {
                        it.level == TelemetryStatus.WARNING
                    },

                errorCount =
                    events.count {
                        it.level == TelemetryStatus.ERROR
                    },

                moduleCounts = moduleMap,

                firstTimestamp =
                    validTimestamps.minOrNull(),

                lastTimestamp =
                    validTimestamps.maxOrNull()
            )
        }
    }
}