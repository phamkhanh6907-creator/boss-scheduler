package com.example.bossscheduler.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.bossscheduler.model.AutomationConfig
import com.example.bossscheduler.model.ScheduleEntry
import com.example.bossscheduler.model.TaskProfile
import com.example.bossscheduler.model.TaskStep
import com.example.bossscheduler.model.parseProfilesJson
import com.example.bossscheduler.model.parseSchedulesJson
import com.example.bossscheduler.model.parseStepsJson
import com.example.bossscheduler.model.toProfilesJson
import com.example.bossscheduler.model.toSchedulesJson
import com.example.bossscheduler.model.toStepsJson
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Simple local persistence using SharedPreferences + internal files directory for cropped templates.
 */
class BossRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val templatesDir: File = File(context.filesDir, "templates").apply { mkdirs() }

    fun loadConfig(): AutomationConfig {
        val legacySteps = parseStepsJson(prefs.getString(KEY_STEPS, null))
        var profiles = parseProfilesJson(prefs.getString(KEY_PROFILES, null))
        if (profiles.isEmpty()) {
            profiles = listOf(
                TaskProfile(
                    id = ScheduleEntry.DEFAULT_PROFILE_ID,
                    name = "Default Task",
                    steps = legacySteps
                )
            )
            saveProfiles(profiles)
        }
        return AutomationConfig(
            targetPackage = prefs.getString(KEY_TARGET_PKG, "") ?: "",
            targetAppName = prefs.getString(KEY_TARGET_NAME, "") ?: "",
            launchWaitMs = prefs.getLong(KEY_LAUNCH_WAIT_MS, 10_000L),
            lockScreenWhenDone = prefs.getBoolean(KEY_LOCK_DONE, true),
            returnHomeWhenDone = prefs.getBoolean(KEY_HOME_DONE, true),
            pendingRunSinceMs = prefs.getLong(KEY_PENDING_SINCE, 0L),
            pendingProfileId = prefs.getString(KEY_PENDING_PROFILE_ID, ScheduleEntry.DEFAULT_PROFILE_ID)
                ?: ScheduleEntry.DEFAULT_PROFILE_ID,
            schedules = parseSchedulesJson(prefs.getString(KEY_SCHEDULES, null)),
            profiles = profiles,
            steps = profiles.first().steps
        )
    }

    fun saveProfiles(profiles: List<TaskProfile>) {
        prefs.edit().putString(KEY_PROFILES, profiles.toProfilesJson()).apply()
    }

    fun getProfile(profileId: String?): TaskProfile {
        val profiles = loadConfig().profiles
        if (profileId.isNullOrBlank()) return profiles.first()
        return profiles.firstOrNull { it.id == profileId } ?: profiles.first()
    }

    fun saveTargetApp(packageName: String, appName: String) {
        prefs.edit()
            .putString(KEY_TARGET_PKG, packageName)
            .putString(KEY_TARGET_NAME, appName)
            .apply()
    }

    fun saveOptions(launchWaitMs: Long, returnHomeWhenDone: Boolean, lockScreenWhenDone: Boolean) {
        prefs.edit()
            .putLong(KEY_LAUNCH_WAIT_MS, launchWaitMs.coerceAtLeast(1_000L))
            .putBoolean(KEY_HOME_DONE, returnHomeWhenDone)
            .putBoolean(KEY_LOCK_DONE, lockScreenWhenDone)
            .apply()
    }

    fun saveSchedules(schedules: List<ScheduleEntry>) {
        prefs.edit().putString(KEY_SCHEDULES, schedules.toSchedulesJson()).apply()
    }

    fun saveSteps(steps: List<TaskStep>) {
        prefs.edit().putString(KEY_STEPS, steps.toStepsJson()).apply()
    }

    fun markPendingRun(profileId: String = ScheduleEntry.DEFAULT_PROFILE_ID, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_PENDING_SINCE, nowMs)
            .putString(KEY_PENDING_PROFILE_ID, profileId)
            .apply()
    }

    fun getPendingProfileId(): String =
        prefs.getString(KEY_PENDING_PROFILE_ID, ScheduleEntry.DEFAULT_PROFILE_ID)
            ?: ScheduleEntry.DEFAULT_PROFILE_ID

    fun clearPendingRun() {
        prefs.edit().putLong(KEY_PENDING_SINCE, 0L).apply()
    }

    fun hasFreshPendingRun(maxAgeMs: Long = 30 * 60_000L): Boolean {
        val ts = prefs.getLong(KEY_PENDING_SINCE, 0L)
        return ts > 0L && (System.currentTimeMillis() - ts) in 0..maxAgeMs
    }

    fun saveLastRunLog(message: String) {
        prefs.edit().putString(KEY_LAST_LOG, message).apply()
    }

    fun getLastRunLog(): String =
        prefs.getString(KEY_LAST_LOG, "No runs yet.") ?: "No runs yet."

    fun saveTemplateBitmap(bitmap: Bitmap): String {
        val fileName = "tpl_${UUID.randomUUID().toString().take(8)}.png"
        val outFile = File(templatesDir, fileName)
        FileOutputStream(outFile).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
        return fileName
    }

    fun loadTemplateBitmap(fileName: String?): Bitmap? {
        if (fileName.isNullOrBlank()) return null
        val file = File(templatesDir, fileName)
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.absolutePath)
    }

    fun deleteTemplate(fileName: String?) {
        if (fileName.isNullOrBlank()) return
        val file = File(templatesDir, fileName)
        if (file.exists()) file.delete()
    }

    companion object {
        private const val PREFS_NAME = "boss_scheduler_prefs"
        private const val KEY_TARGET_PKG = "target_package"
        private const val KEY_TARGET_NAME = "target_app_name"
        private const val KEY_LAUNCH_WAIT_MS = "launch_wait_ms"
        private const val KEY_HOME_DONE = "home_when_done"
        private const val KEY_LOCK_DONE = "lock_when_done"
        private const val KEY_PENDING_SINCE = "pending_run_since"
        private const val KEY_PENDING_PROFILE_ID = "pending_profile_id"
        private const val KEY_SCHEDULES = "schedules_json"
        private const val KEY_PROFILES = "profiles_json"
        private const val KEY_STEPS = "steps_json"
        private const val KEY_LAST_LOG = "last_run_log"
    }
}
