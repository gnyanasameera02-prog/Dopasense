package com.example.dopasense

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.BackoffPolicy
import com.example.dopasense.worker.MidnightRewardWorker // <-- THIS FIXES THE ERRORS!
import java.util.Calendar
import java.util.concurrent.TimeUnit

fun scheduleMidnightRewards(context: Context) {
    val currentDate = Calendar.getInstance()

    // Find exactly 11:59 PM tonight
    val dueDate = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 0)
    }

    if (dueDate.before(currentDate)) {
        dueDate.add(Calendar.HOUR_OF_DAY, 24)
    }

    val initialDelay = dueDate.timeInMillis - currentDate.timeInMillis

    val dailyWorkRequest = PeriodicWorkRequestBuilder<MidnightRewardWorker>(1, TimeUnit.DAYS)
        .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
        // If it fires early (like 9:30 PM) and hits Result.retry(), wait exactly 1 hour before trying again
        .setBackoffCriteria(
            BackoffPolicy.LINEAR,
            1,
            TimeUnit.HOURS
        )
        .build()

    // Changed to KEEP so your daily midnight timer stays locked in and doesn't reset
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "MidnightRewardWork",
        ExistingPeriodicWorkPolicy.KEEP,
        dailyWorkRequest
    )
}

// TEMPORARY TEST FUNCTION: Fires the reward exactly 10 seconds from now
fun testMidnightRewardNow(context: Context) {
    val testRequest = androidx.work.OneTimeWorkRequestBuilder<MidnightRewardWorker>()
        .setInitialDelay(10, TimeUnit.SECONDS)
        .build()

    WorkManager.getInstance(context).enqueue(testRequest)
}