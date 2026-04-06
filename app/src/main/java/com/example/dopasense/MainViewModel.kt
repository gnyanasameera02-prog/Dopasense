package com.example.dopasense

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dopasense.data.AppUsageLog
import com.example.dopasense.data.DailyReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Calendar
import android.content.Context

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as DopaSenseApplication).repository

    val recentReports: StateFlow<List<DailyReport>> = repository.last7DaysReports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _displayUsage = MutableStateFlow<List<AppUsageLog>>(emptyList())
    val displayUsage: StateFlow<List<AppUsageLog>> = _displayUsage.asStateFlow()

    private val _displayReport = MutableStateFlow<DailyReport?>(null)
    val displayReport: StateFlow<DailyReport?> = _displayReport.asStateFlow()

    private val _isViewingPast = MutableStateFlow(false)
    val isViewingPast: StateFlow<Boolean> = _isViewingPast.asStateFlow()
    private val prefs = application.getSharedPreferences("DopaSensePrefs", Context.MODE_PRIVATE)

    private val _totalZenPoints = MutableStateFlow(0)
    val totalZenPoints: StateFlow<Int> = _totalZenPoints.asStateFlow()

    private val _yesterdayTargetScore = MutableStateFlow(60) // Default fallback
    val yesterdayTargetScore: StateFlow<Int> = _yesterdayTargetScore.asStateFlow()

    fun refreshRealData() {
        viewModelScope.launch {
            repository.processRealDataForToday()

            // 1. Get the freshest Zen Points
            _totalZenPoints.value = prefs.getInt("totalZenPoints", 0)

            // 2. Calculate what yesterday's date was using a specific calendar
            val yesterdayCalendar = Calendar.getInstance()
            yesterdayCalendar.add(Calendar.DAY_OF_YEAR, -1)
            val yesterdayString = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(yesterdayCalendar.time)

            // 3. Get exactly yesterday's score from the DB
            val pastReport = repository.getReportByDate(yesterdayString)
            _yesterdayTargetScore.value = pastReport?.dopamineScore ?: 60

            // 4. Use a SEPARATE calendar for today's midnight math
            val todayCalendar = Calendar.getInstance()
            todayCalendar.set(Calendar.HOUR_OF_DAY, 0)
            todayCalendar.set(Calendar.MINUTE, 0)
            todayCalendar.set(Calendar.SECOND, 0)
            todayCalendar.set(Calendar.MILLISECOND, 0)

            loadDataForDate(todayCalendar.timeInMillis, LocalDate.now().toString())
            _isViewingPast.value = false
        }
    }

    fun loadPastData(dateString: String) {
        viewModelScope.launch {
            val parts = dateString.split("-")
            if (parts.size == 3) {
                val calendar = Calendar.getInstance()
                calendar.set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
                calendar.set(Calendar.MILLISECOND, 0)

                loadDataForDate(calendar.timeInMillis, dateString)
                _isViewingPast.value = true
            }
        }
    }

    private suspend fun loadDataForDate(timestamp: Long, dateString: String) {
        _displayUsage.value = repository.getUsageForDate(timestamp)
        _displayReport.value = repository.getReportByDate(dateString) ?: recentReports.value.firstOrNull()
    }
}