package com.vtop.ui.screens.main

import java.io.File

fun interface FetchCallback {
    fun onResult(data: Map<String, String>?)
}

interface OutingActionHandler {
    fun onWeekendSubmit(place: String, purpose: String, date: String, time: String, contact: String, callback: FetchCallback)
    fun onGeneralSubmit(place: String, purpose: String, fromDate: String, toDate: String, fromTime: String, toTime: String, callback: FetchCallback)
    fun onVacationSubmit(place: String, purpose: String, fromDate: String, toDate: String, fromTime: String, toTime: String, callback: FetchCallback)
    fun onDelete(id: String, type: String)
    fun onViewPass(id: String, type: String, onReady: (File?) -> Unit)
    fun onFetchGeneralFormData(callback: FetchCallback)
    fun onFetchWeekendFormData(callback: FetchCallback)
    fun onFetchVacationFormData(callback: FetchCallback)
}