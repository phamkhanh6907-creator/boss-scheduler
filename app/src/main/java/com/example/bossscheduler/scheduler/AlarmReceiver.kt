package com.example.bossscheduler.scheduler

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.bossscheduler.R
import com.example.bossscheduler.automation.TaskRunner
import com.example.bossscheduler.data.BossRepository
import com.example.bossscheduler.ui.UnlockPromptActivity

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scheduleTime = intent.getStringExtra(AlarmScheduler.EXTRA_SCHEDULE_TIME) ?: "Scheduled"
        val profileId = intent.getStringExtra(AlarmScheduler.EXTRA_PROFILE_ID)
        val repo = BossRepository(context)

        // Schedule the next occurrence (tomorrow) immediately.
        AlarmScheduler.rescheduleAll(context)

        // Briefly wake the screen so Android can launch the app or prompt to unlock.
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        @Suppress("DEPRECATION")
        val wakeLock = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "BossScheduler:AlarmWake"
        )
        wakeLock.acquire(10_000L)

        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!km.isKeyguardLocked || !km.isKeyguardSecure) {
            // Phone is unlocked (or using Extend Unlock): run immediately.
            TaskRunner.start(context, "Schedule $scheduleTime", profileId)
        } else {
            // Phone has a PIN/password lock screen: mark pending and ask the user to unlock.
            repo.markPendingRun(profileId ?: repo.loadConfig().profiles.first().id)
            repo.saveLastRunLog("Waiting for unlock to run $scheduleTime task.")
            showUnlockNotification(context, scheduleTime, profileId)
        }
    }

    private fun showUnlockNotification(context: Context, scheduleTime: String, profileId: String?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Scheduled Boss Runs",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when a scheduled game task is ready to run."
        }
        nm.createNotificationChannel(channel)

        val fullScreenIntent = Intent(context, UnlockPromptActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(AlarmScheduler.EXTRA_SCHEDULE_TIME, scheduleTime)
            putExtra(AlarmScheduler.EXTRA_PROFILE_ID, profileId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(R.string.unlock_notification_title))
            .setContentText("Unlock your phone to start the $scheduleTime game task.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "boss_schedule_channel"
        const val NOTIFICATION_ID = 1001
    }
}
