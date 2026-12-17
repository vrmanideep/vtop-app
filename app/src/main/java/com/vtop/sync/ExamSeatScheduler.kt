package com.vtop.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.vtop.models.ExamScheduleModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

object ExamSeatScheduler {
    private const val TAG = "EXAM_QUEUE"

    fun buildExamQueue(context: Context, exams: List<ExamScheduleModel>) {
        if (exams.isEmpty()) return

        val workManager = WorkManager.getInstance(context)
        val dateFormat = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
        val now = Calendar.getInstance()
        val scheduledSlots = mutableSetOf<String>()

        for (exam in exams) {
            if (exam.examDate.isBlank() || exam.examDate.contains("TBD", ignoreCase = true) || exam.examDate == "-") {
                continue
            }
            try {
                val examDate = dateFormat.parse(exam.examDate) ?: continue
                val dateKey = SimpleDateFormat("yyyyMMdd", Locale.ENGLISH).format(examDate)
                val isFat = exam.examType.uppercase(Locale.ENGLISH).contains("FAT")

                // 1. Deduplicated 7:01 AM Sync per date
                val morningId = "EXAM_MORNING_$dateKey"
                if (scheduledSlots.add(morningId)) {
                    val morningTarget = Calendar.getInstance().apply {
                        time = examDate
                        set(Calendar.HOUR_OF_DAY, 7)
                        set(Calendar.MINUTE, 1)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (morningTarget.after(now)) {
                        val delay = morningTarget.timeInMillis - now.timeInMillis
                        queueSyncWorker(workManager, morningId, delay)
                    }
                }

                // 2. Deduplicated 12:01 PM Sync per date (only for non-FAT exams)
                if (!isFat) {
                    val afternoonId = "EXAM_AFTERNOON_$dateKey"
                    if (scheduledSlots.add(afternoonId)) {
                        val afternoonTarget = Calendar.getInstance().apply {
                            time = examDate
                            set(Calendar.HOUR_OF_DAY, 12)
                            set(Calendar.MINUTE, 1)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        if (afternoonTarget.after(now)) {
                            val delay = afternoonTarget.timeInMillis - now.timeInMillis
                            queueSyncWorker(workManager, afternoonId, delay)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse date for ${exam.courseCode}: ${e.message}")
            }
        }
    }

    private fun queueSyncWorker(workManager: WorkManager, uniqueId: String, actualDelayInMillis: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val inputData = Data.Builder()
            .putString(SyncManager.KEY_TRIGGER_TAG, SyncManager.TAG_EXAM)
            .putBoolean(SyncManager.KEY_IS_EXAM_SYNC, true)
            .build()
        val syncRequest = OneTimeWorkRequestBuilder<VtopSyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(actualDelayInMillis, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag("VTOP_SYNC")
            .addTag(SyncManager.TAG_EXAM)
            .build()
        workManager.enqueueUniqueWork(
            uniqueId,
            ExistingWorkPolicy.REPLACE,
            syncRequest
        )
        Log.d(TAG, "SYNC QUEUE: $uniqueId scheduled to fire in ${actualDelayInMillis / 1000 / 60} minutes.")
    }
}