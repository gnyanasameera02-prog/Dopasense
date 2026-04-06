package com.example.dopasense.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.dopasense.MainActivity

class WeeklyReportWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // In the future, you can query your Room DB right here to calculate the exact % change.
        sendWeeklyNotification(applicationContext)
        return Result.success()
    }

    private fun sendWeeklyNotification(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // RENAMED ID: Forces Android to create a fresh, High-Priority channel!
        val channelId = "dopasense_weekly_insights_v2"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // UPGRADED to IMPORTANCE_HIGH
            val channel = NotificationChannel(
                channelId,
                "Weekly Insights",
                NotificationManager.IMPORTANCE_HIGH
            )
            channel.setShowBadge(true) // Optional: Adds the little dot on your app icon
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("SHOW_WEEKLY_REPORT", true)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_report_image) // Ensure this icon exists!
            .setContentTitle("Weekly Wellbeing Report 📊")
            .setContentText("Your new insights are ready. Tap to view.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "Your new insights are ready. Did your addiction risk increase this week? Tap to find out."
            ))
            // UPGRADED to PRIORITY_HIGH for older phones
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // ADDED THE SECRET KEY: Forces sound and vibration to trigger the pop-up!
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(202, notification)
    }
}

// TEMPORARY TEST FUNCTION: Fires the report exactly 10 seconds from now
fun testWeeklyReportNow(context: Context) {
    val testRequest = androidx.work.OneTimeWorkRequestBuilder<WeeklyReportWorker>()
        .setInitialDelay(10, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    androidx.work.WorkManager.getInstance(context).enqueue(testRequest)
}