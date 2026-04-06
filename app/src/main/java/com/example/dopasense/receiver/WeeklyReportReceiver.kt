package com.example.dopasense.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.dopasense.worker.WeeklyReportWorker

class WeeklyReportReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // 1. The alarm just rang! Fire your existing worker immediately.
        val workRequest = OneTimeWorkRequestBuilder<WeeklyReportWorker>().build()
        WorkManager.getInstance(context).enqueue(workRequest)

        // 2. Reschedule the alarm for next Sunday at 10:00 PM
        AlarmScheduler.scheduleNextWeeklyReport(context)
    }
}