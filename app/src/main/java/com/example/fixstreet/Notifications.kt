package com.example.fixstreet

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.content.ContextCompat

/**
 * Notifications
 *
 * Centralized helper object for creating and showing notifications related to reports.
 * Responsibilities:
 * - Create the app's notification channel(s) (Android 8.0+ requirement).
 * - Provide runtime-safe notification posting (checks POST_NOTIFICATIONS on Android 13+).
 * - Build PendingIntents that open ReportDetailActivity with the correct back stack.
 *
 * Usage:
 * - Call createChannels(context) once (e.g., in MainActivity.onCreate).
 * - Use notifyReportCreated(...) when a new report is saved.
 * - Use notifyReportUpdated(...) when a report's status changes.
 */
object Notifications {

    /** Single channel used for all report-related notifications. */
    const val CHANNEL_REPORTS = "reports_channel"

    /**
     * Creates the notification channel for Android O+ devices.
     * Should be called once during app startup (safe to call multiple times).
     */
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_REPORTS) == null) {
                val ch = NotificationChannel(
                    CHANNEL_REPORTS,
                    "Reports",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Ειδοποιήσεις για νέα/ενημερωμένα reports"
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    /**
     * Checks whether POST_NOTIFICATIONS is granted on Android 13+ (Tiramisu).
     * On lower APIs, this permission doesn't exist, so we return true.
     */
    private fun hasPostNotifPermission(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            ContextCompat.checkSelfPermission(
                ctx, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        else true

    /**
     * Utility for selecting immutable flag on Android M+ to harden PendingIntent.
     * Returns 0 on lower APIs where the flag is not available.
     */
    private fun pendingIntentFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_IMMUTABLE else 0

    /**
     * Builds a back-stack-aware PendingIntent to open ReportDetailActivity for a specific reportId.
     * Uses TaskStackBuilder so that the system back button navigates correctly to parent activities.
     */
    private fun piToReport(ctx: Context, reportId: String): PendingIntent? {
        val intent = Intent(ctx, ReportDetailActivity::class.java).apply {
            putExtra("reportId", reportId)
        }
        return TaskStackBuilder.create(ctx).run {
            addNextIntentWithParentStack(intent)
            getPendingIntent(
                202,
                PendingIntent.FLAG_UPDATE_CURRENT or pendingIntentFlags()
            )
        }
    }

    /**
     * Shows a notification indicating that a report was created.
     * Requires the POST_NOTIFICATIONS permission on Android 13+; otherwise no-op.
     */
    @SuppressLint("MissingPermission") // We perform our own runtime permission check
    fun notifyReportCreated(context: Context, reportId: String) {
        createChannels(context)
        if (!hasPostNotifPermission(context)) return

        val notif = NotificationCompat.Builder(context, CHANNEL_REPORTS)
            .setSmallIcon(R.drawable.ic_add_24)   // Use any appropriate small icon drawable
            .setContentTitle("Καταχωρήθηκε το report σου")
            .setContentText("Πάτησε για να δεις τις λεπτομέρειες.")
            .setContentIntent(piToReport(context, reportId)) // Deep link to detail screen
            .setAutoCancel(true)                              // Dismiss on tap
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        // Use a stable notification id derived from the reportId hash
        NotificationManagerCompat.from(context).notify(reportId.hashCode(), notif)
    }

    /**
     * Shows a notification when a report is updated (e.g., marked as "fixed").
     * Requires the POST_NOTIFICATIONS permission on Android 13+; otherwise no-op.
     */
    @SuppressLint("MissingPermission")
    fun notifyReportUpdated(ctx: Context, reportId: String, newStatus: String) {
        createChannels(ctx)
        if (!hasPostNotifPermission(ctx)) return

        val notif = NotificationCompat.Builder(ctx, CHANNEL_REPORTS)
            .setSmallIcon(R.drawable.ic_list_24)
            .setContentTitle("Report updated")
            .setContentText("Status: $newStatus")
            .setContentIntent(piToReport(ctx, reportId)) // Open details on tap
            .setAutoCancel(true)
            .build()

        // Using a fixed id here (1002) groups subsequent updates under the same notification
        NotificationManagerCompat.from(ctx).notify(1002, notif)
    }
}
