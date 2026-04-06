package com.example.dopasense.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.dopasense.service.AccessibilityHelper

class HealthCheckWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        // If the OS secretly turned off our Accessibility Shield...
        if (!AccessibilityHelper.isAccessibilityServiceEnabled(context)) {
            sendRecoveryNotification(context)
        }
        return Result.success()
    }

    private fun sendRecoveryNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // RENAMED ID: Forces Android to create a fresh, High-Priority channel!
        val channelId = "dopasense_system_alerts_v2"

        // Create the channel if it doesn't exist
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "System Alerts",
                NotificationManager.IMPORTANCE_HIGH // <-- REQUIRED FOR POP-UPS
            )
            channel.setShowBadge(true)
            manager.createNotificationChannel(channel)
        }

        // --- Safety Check for Android 13+ ---
        // If the user hasn't granted the permission, Android won't let us post.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return // Abort if we don't have permission, to prevent a crash
            }
        }
        // ------------------------------------------

        val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            999,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = "Your phone stopped the background tracker. Tap here to turn it back ON."

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("DopaSense Shield Disabled! ⚠️")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH) // <-- FOR OLDER ANDROID VERSIONS
            .setDefaults(NotificationCompat.DEFAULT_ALL)   // <-- THE SECRET KEY: Forces the pop-up!
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(999, notification)
    }
}