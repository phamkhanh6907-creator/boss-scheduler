package com.example.bossscheduler.ui

import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.bossscheduler.automation.TaskRunner
import com.example.bossscheduler.scheduler.AlarmScheduler

/**
 * Shown when a scheduled alarm triggers while the phone has a PIN/password lock screen.
 * Wakes the screen and prompts Android's standard unlock dialog. Once unlocked, starts the game task.
 */
class UnlockPromptActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val scheduleTime = intent.getStringExtra(AlarmScheduler.EXTRA_SCHEDULE_TIME) ?: "Scheduled"
        val profileId = intent.getStringExtra(AlarmScheduler.EXTRA_PROFILE_ID)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager

        if (!km.isKeyguardLocked) {
            TaskRunner.start(this, "Schedule $scheduleTime", profileId)
            finish()
            return
        }

        km.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    TaskRunner.start(this@UnlockPromptActivity, "Schedule $scheduleTime", profileId)
                    finish()
                }

                override fun onDismissCancelled() {
                    Toast.makeText(
                        this@UnlockPromptActivity,
                        "Task waiting — unlock later to run it.",
                        Toast.LENGTH_SHORT
                    ).show()
                    finish()
                }

                override fun onDismissError() {
                    finish()
                }
            }
        )
    }
}
