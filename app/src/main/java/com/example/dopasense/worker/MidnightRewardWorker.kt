package com.example.dopasense.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import androidx.core.content.edit

class MidnightRewardWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("DopaSensePrefs", Context.MODE_PRIVATE)

        val calendar = Calendar.getInstance()
        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)

        // ==========================================
        // 1. THE TIME GATE (THE RETRY FIX)
        // ==========================================
        // If WorkManager gets lazy and fires at 9:30 PM (Hour 21) or any time before 11 PM:
        if (currentHour in 3..22) {
            // Returning 'retry()' instead of 'success()' forces Android to try again later!
            return Result.retry()
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

        // ==========================================
        // 2. DOZE-PROOF DATE ALIGNMENT
        // ==========================================
        // If it runs exactly at 11 PM (Hour 23), we evaluate TODAY.
        // If Doze Mode delays it until Midnight, 1 AM, or 2 AM (Hours 0, 1, 2), we evaluate YESTERDAY.
        if (currentHour in 0..2) {
            calendar.add(Calendar.DAY_OF_YEAR, -1)
        }

        val evaluateDateString = dateFormat.format(calendar.time) // The exact day we are judging

        // ==========================================
        // 3. THE DOUBLE-REWARD LOCK
        // ==========================================
        val lastRewardedDate = prefs.getString("memory_last_reward_date", "")
        if (lastRewardedDate == evaluateDateString) {
            // We already handed out points for this specific day! Safe to exit permanently.
            return Result.success()
        }

        // ==========================================
        // 4. FETCH FROM DATABASE
        // ==========================================
        // Go back one more day to find the target score we had to beat
        calendar.add(Calendar.DAY_OF_YEAR, -1)
        val dayBeforeEvaluateString = dateFormat.format(calendar.time)

        val database = com.example.dopasense.data.AppDatabase.getDatabase(applicationContext)
        val dao = database.appDao()

        val evaluateDayReport = dao.getReportByDate(evaluateDateString)
        val previousDayReport = dao.getReportByDate(dayBeforeEvaluateString)

        // ==========================================
        // 5. THE REAL GAMIFICATION LOGIC
        // ==========================================
        var currentPoints = prefs.getInt("totalZenPoints", 0)

        if (evaluateDayReport != null) {
            // Sync with UI: If the previous day exists, beat it. If Day 1, beat 60!
            val targetScore = previousDayReport?.dopamineScore ?: 60

            if (evaluateDayReport.dopamineScore <= targetScore) {
                // They successfully kept their dopamine below the limit! (+15 XP)
                currentPoints += 15
            }
        }

        // Save the new score AND the date we just rewarded safely back to memory
        prefs.edit {
            putInt("totalZenPoints", maxOf(0, currentPoints))
            putString("memory_last_reward_date", evaluateDateString)
        }

        // We finished the job perfectly for today.
        return Result.success()
    }
}