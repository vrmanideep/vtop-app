package com.vtop.telemetry.viewer

import com.vtop.telemetry.model.TelemetryEvent
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.model.TelemetryStatus

/**
 * Filtering options for the telemetry viewer.
 */
data class TelemetryFilter(

    val module: TelemetryModule? = null,

    val level: TelemetryStatus? = null,

    val tag: String? = null,

    val thread: String? = null,

    val pid: Int? = null
) {

    @Suppress("SENSELESS_COMPARISON")
    fun apply(
        events: List<TelemetryEvent>
    ): List<TelemetryEvent> {

        return events.filter { event ->

            val eventModule: TelemetryModule? = event.module
            val eventLevel: TelemetryStatus? = event.level
            val eventTag: String = event.tag ?: ""
            val eventThread: String = event.thread ?: ""
            val eventPid: Int? = event.pid

            (module == null || eventModule == module) &&

                    (level == null || eventLevel == level) &&

                    (tag.isNullOrBlank() ||
                            eventTag.contains(
                                tag,
                                ignoreCase = true
                            )) &&

                    (thread.isNullOrBlank() ||
                            eventThread.contains(
                                thread,
                                ignoreCase = true
                            )) &&

                    (pid == null || eventPid == pid)
        }
    }

    companion object {

        val NONE = TelemetryFilter()
    }
}