package com.example.dopasense.receiver

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

object AlarmScheduler {

    fun scheduleNextWeeklyReport(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, WeeklyReportReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            202,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance()

        // 1. Calculate exactly how many days until Sunday
        var daysUntilSunday = Calendar.SUNDAY - calendar.get(Calendar.DAY_OF_WEEK)
        if (daysUntilSunday < 0) {
            daysUntilSunday += 7 // Push to next week if we are already past Sunday
        }

        // 2. Add those exact days safely
        calendar.add(Calendar.DAY_OF_YEAR, daysUntilSunday)

        // 3. Lock in the target time (11:00 PM)
        calendar.set(Calendar.HOUR_OF_DAY, 23)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)

        // 4. Catch if it is currently Sunday AFTER 11:00 PM
        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 7)
        }

        try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )
        } catch (e: SecurityException) {
            // Android 14+ requires explicit SCHEDULE_EXACT_ALARM permission
            e.printStackTrace()
        }
    }
}