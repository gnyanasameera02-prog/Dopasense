package com.example.dopasense.repository

import android.content.Context
import com.example.dopasense.data.AppDao
import com.example.dopasense.data.AppUsageLog
import com.example.dopasense.data.DailyReport
import com.example.dopasense.data.UsageCollector
import com.example.dopasense.ml.ScoringEngine
import com.example.dopasense.ml.AppClassifier // <-- Make sure this import is here!
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AppRepository(private val appDao: AppDao, private val context: Context) {

    val last7DaysReports: Flow<List<DailyReport>> = appDao.getLast7DaysReports()

    suspend fun processRealDataForToday() {
        withContext(Dispatchers.IO) {
            val calendar = java.util.Calendar.getInstance()
            calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
            calendar.set(java.util.Calendar.MINUTE, 0)
            calendar.set(java.util.Calendar.SECOND, 0)
            calendar.set(java.util.Calendar.MILLISECOND, 0)
            val todayStart = calendar.timeInMillis

            // CRITICAL STEP: Clear old data first!
            appDao.deleteUsageForDay(todayStart)

            // 1. WAKE UP THE ML ENGINE
            val mlClassifier = AppClassifier(context)

            // Collect new clean data
            val collector = UsageCollector(context)
            val logs = collector.getTodayUsage()

            var totalTime = 0L
            var dopamineScoreRaw = 0.0
            var maxApp = "None"
            var maxDuration = 0L

            for (log in logs) {
                // 2. ASK THE AI IF WE DON'T KNOW THE CATEGORY
                val smartCategory = if (log.category == "Unknown" || log.category == "Utilities") {
                    mlClassifier.classify(log.appName)
                } else {
                    log.category
                }

                // 3. CREATE AN UPDATED LOG WITH THE AI'S GUESS
                val updatedLog = log.copy(category = smartCategory)

                // Save the SMART log to the database
                appDao.insertUsage(updatedLog)
                totalTime += updatedLog.durationMinutes

                // Calculate score using the SMART category
                val score = ScoringEngine.calculateDopamineScore(
                    updatedLog.durationMinutes,
                    updatedLog.notificationCount,
                    updatedLog.category
                )
                dopamineScoreRaw += score

                if (updatedLog.durationMinutes > maxDuration) {
                    maxDuration = updatedLog.durationMinutes
                    maxApp = updatedLog.appName
                }
            }

            val finalDopamineScore = dopamineScoreRaw.toInt()

            // Safe bounded risk score
            val riskScore = (totalTime / 3).toInt().coerceAtMost(100)

            val report = DailyReport(
                date = java.time.LocalDate.now().toString(),
                totalScreenTime = totalTime,
                dopamineScore = finalDopamineScore,
                addictionScore = riskScore,
                mostUsedApp = maxApp
            )
            appDao.insertReport(report)
        }
    }

    // Keep these helper functions
    suspend fun saveDailyReport(report: DailyReport) = appDao.insertReport(report)
    suspend fun getUsageForDate(date: Long): List<AppUsageLog> {
        return appDao.getUsageForDay(date)
    }
    suspend fun getReportByDate(date: String): DailyReport? {
        return appDao.getReportByDate(date)
    }
}