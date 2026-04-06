package com.example.dopasense.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.example.dopasense.ml.AppClassifier
import java.util.Calendar

class UsageCollector(private val context: Context) {

    private val classifier = AppClassifier(context)

    fun getTodayUsage(): List<AppUsageLog> {
        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val packageManager = context.packageManager

        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val startTime = calendar.timeInMillis
        val endTime = System.currentTimeMillis()

        val events = usageStatsManager.queryEvents(startTime, endTime)
        val event = UsageEvents.Event()

        val openTimes = mutableMapOf<String, Long>()
        val totalTimes = mutableMapOf<String, Long>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName
            val time = event.timeStamp

            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                openTimes[pkg] = time
            } else if (event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                if (openTimes.containsKey(pkg)) {
                    val duration = time - openTimes[pkg]!!
                    totalTimes[pkg] = (totalTimes[pkg] ?: 0L) + duration
                    openTimes.remove(pkg)
                }
            }
        }

        for ((pkg, openTime) in openTimes) {
            val duration = endTime - openTime
            totalTimes[pkg] = (totalTimes[pkg] ?: 0L) + duration
        }

        val appLogs = mutableListOf<AppUsageLog>()

        for ((packageName, totalMillis) in totalTimes) {
            val minutes = totalMillis / 1000 / 60

            if (minutes < 1) continue
            if (isSystemLauncher(packageName)) continue

            try {
                val appInfo = packageManager.getApplicationInfo(packageName, 0)
                val appName = packageManager.getApplicationLabel(appInfo).toString()

                // 1. Ask Android for the official category
                // NOTICE: We changed "categoryString" to "finalCategory" here
                var finalCategory = when (appInfo.category) {
                    android.content.pm.ApplicationInfo.CATEGORY_SOCIAL -> "Social"
                    android.content.pm.ApplicationInfo.CATEGORY_GAME -> "Gaming"
                    android.content.pm.ApplicationInfo.CATEGORY_AUDIO -> "Entertainment"
                    android.content.pm.ApplicationInfo.CATEGORY_VIDEO -> "Entertainment"
                    android.content.pm.ApplicationInfo.CATEGORY_IMAGE -> "Photography"
                    android.content.pm.ApplicationInfo.CATEGORY_NEWS -> "News"
                    android.content.pm.ApplicationInfo.CATEGORY_MAPS -> "Navigation"
                    android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
                    android.content.pm.ApplicationInfo.CATEGORY_UNDEFINED -> "Undefined"
                    else -> "Other"
                }

                // 2. The Intelligent Fallback!
                // NOTICE: We updated these to use "finalCategory" as well
                if (finalCategory == "Undefined" || finalCategory == "Other") {
                    finalCategory = guessCategoryFromPackageName(appInfo.packageName)
                }

                appLogs.add(
                    AppUsageLog(
                        packageName = packageName,
                        appName = appName,
                        category = finalCategory,
                        date = startTime,
                        durationMinutes = minutes,
                        notificationCount = 0
                    )
                )
            } catch (e: PackageManager.NameNotFoundException) {
                continue
            }
        }

        return appLogs.sortedByDescending { it.durationMinutes }
    }

    private fun isSystemLauncher(packageName: String): Boolean {
        return packageName.contains("launcher") ||
                packageName.contains("nexuslauncher") ||
                packageName.contains("miui.home") ||
                packageName.contains("oneui.home") ||
                packageName.contains("bbk.launcher")
    }
}

fun guessCategoryFromPackageName(packageName: String): String {
    val lowerPackage = packageName.lowercase()

    return when {
        // Self-awareness for your own app
        lowerPackage.contains("dopasense") || lowerPackage.contains("wellbeing") || lowerPackage.contains("health") -> "Wellbeing"

        // Catching the highly addictive ones
        lowerPackage.contains("game") || lowerPackage.contains("play") || lowerPackage.contains("puzzle") || lowerPackage.contains("rpg") -> "Gaming"
        lowerPackage.contains("social") || lowerPackage.contains("chat") || lowerPackage.contains("meet") || lowerPackage.contains("dating") -> "Social"
        lowerPackage.contains("video") || lowerPackage.contains("stream") || lowerPackage.contains("movie") || lowerPackage.contains("music") || lowerPackage.contains("tube") -> "Entertainment"
        // Catching image and camera apps
        lowerPackage.contains("photo") || lowerPackage.contains("cam") || lowerPackage.contains("image") || lowerPackage.contains("gallery") || lowerPackage.contains("pic") -> "Photography"
        // Catching the safe/utility ones
        lowerPackage.contains("news") || lowerPackage.contains("paper") || lowerPackage.contains("mag") -> "News"
        lowerPackage.contains("bank") || lowerPackage.contains("pay") || lowerPackage.contains("finance") || lowerPackage.contains("calc") -> "Productivity"
        lowerPackage.contains("edu") || lowerPackage.contains("learn") || lowerPackage.contains("school") || lowerPackage.contains("read") -> "Education"
        lowerPackage.contains("map") || lowerPackage.contains("nav") || lowerPackage.contains("ride") -> "Navigation"

        // If there are absolutely no clues
        else -> "Unknown"
    }
}