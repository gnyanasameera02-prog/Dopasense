package com.example.dopasense.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import com.example.dopasense.MainActivity
import com.example.dopasense.data.UsageCollector
import com.example.dopasense.data.AppDatabase
import kotlinx.coroutines.*
import java.util.Calendar
import java.util.Locale
import androidx.core.content.edit

class ImmortalTrackingService : AccessibilityService() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private var trackingJob: Job? = null

    // Memory Variables for Psychological Triggers
    private var lastLateNightAlertTime = 0L
    private var lastHighScoreAlertTime = 0L
    private var lastAlertedScore = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // For Android 14+
                startForeground(
                    888,
                    createPersistentNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE // Or TYPE_HEALTH
                )
            } else {
                // For older Android versions
                startForeground(888, createPersistentNotification())
            }
        } catch (e: Exception) {
            // Swallow error to maintain accessibility switch state on custom OS like Funtouch
        }
        startTrackingLoop()
    }

    private fun createPersistentNotification(): android.app.Notification {
        val channelId = "dopasense_immortal_status"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "DopaSense Status",
                NotificationManager.IMPORTANCE_LOW // <-- PERFECT: Stays silent!
            )
            manager.createNotificationChannel(channel)
        }

        val clickIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, clickIntent, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("DopaSense is Active")
            .setContentText("Mindfully tracking your digital habits.")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .setOngoing(true) // <-- PERFECT: Cannot be swiped away!
            .build()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        sendServiceKilledNotification()
        return super.onUnbind(intent)
    }

    private fun sendServiceKilledNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // UPGRADED: v2 forces the OS to apply the new high-priority rules
        val channelId = "dopasense_critical_alerts_v2"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Critical System Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            channel.setShowBadge(true)
            manager.createNotificationChannel(channel)
        }

        val settingsIntent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            777,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "⚠️ Tracker Disabled!"
        val message = "DopaSense was just turned off. Your screen time and dopamine score are no longer being protected. Tap here to turn it back on."

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL) // <-- THE SECRET KEY: Forces the pop-up!
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(777, notification)
    }

    private fun startTrackingLoop() {
        trackingJob?.cancel()
        trackingJob = serviceScope.launch {
            delay(15_000L) // Boot delay
            while (isActive) {
                checkUsageLimits()
                delay(5 * 60 * 1000L) // 5-minute tracking loop
            }
        }
    }

    private fun isAddictiveCategory(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        try {
            val appInfo = pm.getApplicationInfo(packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                when (appInfo.category) {
                    android.content.pm.ApplicationInfo.CATEGORY_SOCIAL,
                    android.content.pm.ApplicationInfo.CATEGORY_GAME,
                    android.content.pm.ApplicationInfo.CATEGORY_VIDEO -> return true
                }
            }
            val pkg = packageName.lowercase()
            val addictiveKeywords = listOf(
                "instagram", "facebook", "tiktok", "snapchat", "twitter", "x",
                "youtube", "netflix", "prime", "hulu", "disney",
                "game", "pubg", "candycrush", "roblox", "supercell"
            )
            return addictiveKeywords.any { pkg.contains(it) }
        } catch (e: Exception) {
            return false
        }
    }

    private suspend fun checkUsageLimits() {
        val collector = UsageCollector(this@ImmortalTrackingService)
        val todayUsage = collector.getTodayUsage()
        val prefs = getSharedPreferences("DopaSensePrefs", Context.MODE_PRIVATE)
        val currentTime = System.currentTimeMillis()
        val calendar = Calendar.getInstance()

        val year = calendar.get(Calendar.YEAR)
        val month = String.format(Locale.getDefault(), "%02d", calendar.get(Calendar.MONTH) + 1)
        val day = String.format(Locale.getDefault(), "%02d", calendar.get(Calendar.DAY_OF_MONTH))
        val todayDateString = "$year-$month-$day"

        val database = AppDatabase.getDatabase(this@ImmortalTrackingService)
        val currentDailyScore = database.appDao().getTodayDopamineScore(todayDateString) ?: 0

        // =======================================================
        // 1. THE CIRCUIT BREAKER
        // =======================================================
        val lastHighScoreAlertTime = prefs.getLong("memory_high_score_time", 0L)
        var lastAlertedScore = prefs.getInt("memory_last_alerted_score", 0)

        if (currentDailyScore < lastAlertedScore) {
            lastAlertedScore = 0
        }

        if (currentDailyScore > 150) {
            if (lastAlertedScore == 0 || currentDailyScore >= lastAlertedScore + 10) {
                if (currentTime - lastHighScoreAlertTime > 2 * 60 * 60 * 1000L) {

                    sendTimeLimitNotification("Dopamine Overload 🚨", "Your daily score is critically high ($currentDailyScore). Please step away.If you aren't using your phone, make sure your heavy apps are fully closed!", 9999)

                    prefs.edit {
                        putLong("memory_high_score_time", currentTime)
                        putInt("memory_last_alerted_score", currentDailyScore)
                    }
                }
            }
        }

        // =======================================================
        // 1.5 THE DAILY BEDTIME ALARM
        // =======================================================
        val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
        val isLateNight = currentHour >= 23 || currentHour < 5

        if (isLateNight) {
            val lastBedtimeDate = prefs.getString("memory_bedtime_date", "")

            if (lastBedtimeDate != todayDateString) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager

                if (powerManager.isInteractive) {
                    val bedtimeTitles = listOf("Time for Bed 🌙", "Midnight Curfew 🛑", "Melatonin Blocked 📉")
                    val bedtimeMessages = listOf(
                        "It's past 11:00 PM. Protect your circadian rhythm and plug the phone in.",
                        "Nothing on your feed is more important than your sleep right now.",
                        "The blue light from this screen is actively tricking your brain. Time to log off."
                    )
                    val randomIdx = (0..2).random()

                    sendTimeLimitNotification(bedtimeTitles[randomIdx], bedtimeMessages[randomIdx], 8888)
                    prefs.edit { putString("memory_bedtime_date", todayDateString) }                }
            }
        }

        // =======================================================
        // 2. APP-SPECIFIC TRACKING
        // =======================================================
        todayUsage.forEach { app ->
            if (isAddictiveCategory(this@ImmortalTrackingService, app.packageName)) {

                val activeMemoryKey = "last_known_active_duration_${app.packageName}"
                val lastKnownActiveDuration = prefs.getLong(activeMemoryKey, 0L)
                val actualLastKnown = if (app.durationMinutes < lastKnownActiveDuration) 0L else lastKnownActiveDuration
                val isActivelyUsing = app.durationMinutes > actualLastKnown

                prefs.edit { putLong(activeMemoryKey, app.durationMinutes) }

                if (isActivelyUsing) {

                    // --- A. THE DOOMSCROLL PENALTY ---
                    if (isLateNight) {
                        val lastLateNightAlertTime = prefs.getLong("memory_late_night_time", 0L)
                        val activeMemoryKeyLateNight = "late_night_duration_memory_${app.packageName}"
                        val durationAtLastAlert = prefs.getLong(activeMemoryKeyLateNight, 0L)

                        val actualDurationAtLastAlert = if (app.durationMinutes < durationAtLastAlert) 0L else durationAtLastAlert

                        val hasOneHourPassed = (currentTime - lastLateNightAlertTime > 60 * 60 * 1000L)
                        val hasScrolled15Mins = (app.durationMinutes >= actualDurationAtLastAlert + 15L)

                        if (hasOneHourPassed && hasScrolled15Mins) {
                            val titles = listOf("Still Awake? 🦉", "Put the Phone Down 🛑", "Midnight Doomscrolling 🌙")
                            val messages = listOf(
                                "You've been scrolling for a while since your bedtime warning. Time to stop.",
                                "Your sleep is suffering. Close the app.",
                                "Every extra minute you scroll is stealing energy from tomorrow morning."
                            )
                            val randomIdx = (0..2).random()

                            sendTimeLimitNotification(titles[randomIdx], messages[randomIdx], app.packageName.hashCode() + 1)

                            prefs.edit {
                                putLong("memory_late_night_time", currentTime)
                                putLong(activeMemoryKeyLateNight, app.durationMinutes)
                            }
                        }
                    }

                    // --- B. SCREEN TIME CLIMBING (45/15 Rule) ---
                    if (app.durationMinutes >= 45L) {
                        val memoryKeyDuration = "last_alert_duration_${app.packageName}"
                        var lastAlertDuration = prefs.getLong(memoryKeyDuration, 0L)

                        if (app.durationMinutes < lastAlertDuration) {
                            lastAlertDuration = 0L
                        }

                        if (lastAlertDuration == 0L || app.durationMinutes >= lastAlertDuration + 15L) {
                            val appName = try {
                                val pm = packageManager
                                pm.getApplicationLabel(pm.getApplicationInfo(app.packageName, 0)).toString()
                            } catch (e: Exception) { "this app" }

                            val message = if (app.durationMinutes > 90L) "You've spent ${app.durationMinutes} minutes on $appName today. That is a heavy dopamine load! Please step away."
                            else "You've spent ${app.durationMinutes} minutes on $appName today. Time to give your eyes a rest."

                            sendTimeLimitNotification("Dopamine Check 🛑", message, app.packageName.hashCode())
                            prefs.edit { putLong(memoryKeyDuration, app.durationMinutes) }                        }
                    }
                }
            }
        }
    }

    private fun sendTimeLimitNotification(title: String, message: String, notificationId: Int) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // UPGRADED: v2 forces the OS to apply the new high-priority rules
        val channelId = "dopasense_alerts_v2"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Wellbeing Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            channel.setShowBadge(true)
            manager.createNotificationChannel(channel)
        }

        val clickIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            clickIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL) // <-- THE SECRET KEY: Forces the pop-up!
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(notificationId, notification)
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }
}