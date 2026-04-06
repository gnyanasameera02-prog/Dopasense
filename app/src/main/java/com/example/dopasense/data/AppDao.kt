package com.example.dopasense.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUsage(log: AppUsageLog)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: DailyReport)

    @Query("SELECT * FROM daily_reports ORDER BY date DESC LIMIT 7")
    fun getLast7DaysReports(): Flow<List<DailyReport>>

    @Query("SELECT * FROM app_usage WHERE date = :date ORDER BY durationMinutes DESC")
    suspend fun getUsageForDay(date: Long): List<AppUsageLog>

    @Query("DELETE FROM app_usage WHERE date = :date")
    suspend fun deleteUsageForDay(date: Long)

    @Query("SELECT * FROM daily_reports WHERE date = :date LIMIT 1")
    suspend fun getReportByDate(date: String): DailyReport?

    @Query("SELECT dopamineScore FROM daily_reports WHERE date = :todayDate")
    suspend fun getTodayDopamineScore(todayDate: String): Int?
}