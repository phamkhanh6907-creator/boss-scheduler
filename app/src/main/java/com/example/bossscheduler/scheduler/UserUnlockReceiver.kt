package com.example.bossscheduler.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.bossscheduler.automation.TaskRunner
import com.example.bossscheduler.data.BossRepository

/**
 * Fires when the user unlocks the phone. If a scheduled run is waiting, launches it immediately.
 */
class UserUnlockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_USER_PRESENT) return
        val repo = BossRepository(context)
        if (repo.hasFreshPendingRun()) {
            TaskRunner.start(context, "After Unlock", repo.getPendingProfileId())
        }
    }
}
