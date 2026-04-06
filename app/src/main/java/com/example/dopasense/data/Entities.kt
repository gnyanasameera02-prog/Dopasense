package com.example.dopasense.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_usage")
data class AppUsageLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val packageName: String,
    val appName: String,
    val category: String, // from your ML model
    val date: Long,       // timestamp of the day
    val durationMinutes: Long,
    val notificationCount: Int
)

@Entity(tableName = "daily_reports")
data class DailyReport(
    @PrimaryKey val date: String, // Format "YYYY-MM-DD"
    val totalScreenTime: Long,
    val dopamineScore: Int,
    val addictionScore: Int,
    val mostUsedApp: String
)