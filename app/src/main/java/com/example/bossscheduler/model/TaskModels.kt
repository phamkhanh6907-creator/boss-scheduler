package com.example.bossscheduler.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A daily scheduled trigger time (24-hour clock) linked to a specific task profile.
 */
data class ScheduleEntry(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    val label: String = "",
    val profileId: String = DEFAULT_PROFILE_ID
) {
    fun formatTime(): String = String.format("%02d:%02d", hour, minute)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("hour", hour)
        put("minute", minute)
        put("enabled", enabled)
        put("label", label)
        put("profileId", profileId)
    }

    companion object {
        const val DEFAULT_PROFILE_ID = "default_profile"

        fun fromJson(obj: JSONObject): ScheduleEntry = ScheduleEntry(
            id = obj.optString("id", UUID.randomUUID().toString()),
            hour = obj.optInt("hour", 12).coerceIn(0, 23),
            minute = obj.optInt("minute", 0).coerceIn(0, 59),
            enabled = obj.optBoolean("enabled", true),
            label = obj.optString("label", ""),
            profileId = obj.optString("profileId", DEFAULT_PROFILE_ID).ifBlank { DEFAULT_PROFILE_ID }
        )
    }
}

/**
 * A named sequence of in-game steps (e.g., "Morning Boss", "Daily Claim").
 */
data class TaskProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val steps: List<TaskStep> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("steps", JSONArray().apply { steps.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): TaskProfile {
            val stepsArr = obj.optJSONArray("steps")
            val parsedSteps = if (stepsArr != null) {
                List(stepsArr.length()) { i -> TaskStep.fromJson(stepsArr.getJSONObject(i)) }
            } else {
                emptyList()
            }
            return TaskProfile(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Default Task"),
                steps = parsedSteps
            )
        }
    }
}

enum class StepType {
    /** Wait for a cropped template image to appear on screen, then tap its center. */
    FIND_AND_TAP,

    /** Wait until a template appears (do not tap), useful to detect loading finished or battle end. */
    WAIT_FOR_TEMPLATE,

    /** Fixed delay in milliseconds. */
    WAIT_MS,

    /** Tap a fixed screen coordinate (ratio 0..1 so it scales with orientation/resolution). */
    TAP_POSITION,

    /** Press Android Back button. */
    PRESS_BACK
}

/**
 * One step inside the in-game automation workflow.
 */
data class TaskStep(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: StepType,
    val templateFileName: String? = null,
    val threshold: Float = 0.85f,
    val timeoutMs: Long = 20_000L,
    val delayAfterMs: Long = 1_500L,
    val tapXRatio: Float = 0.5f,
    val tapYRatio: Float = 0.5f,
    val waitMs: Long = 3_000L,
    /** If true and template isn't found before timeout, skip instead of aborting the whole task. */
    val optional: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("type", type.name)
        put("templateFileName", templateFileName ?: JSONObject.NULL)
        put("threshold", threshold.toDouble())
        put("timeoutMs", timeoutMs)
        put("delayAfterMs", delayAfterMs)
        put("tapXRatio", tapXRatio.toDouble())
        put("tapYRatio", tapYRatio.toDouble())
        put("waitMs", waitMs)
        put("optional", optional)
    }

    companion object {
        fun fromJson(obj: JSONObject): TaskStep {
            val rawType = obj.optString("type", StepType.WAIT_MS.name)
            val parsedType = runCatching { StepType.valueOf(rawType) }.getOrDefault(StepType.WAIT_MS)
            val tpl = if (obj.isNull("templateFileName")) null else obj.optString("templateFileName").ifBlank { null }
            return TaskStep(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", parsedType.name),
                type = parsedType,
                templateFileName = tpl,
                threshold = obj.optDouble("threshold", 0.85).toFloat().coerceIn(0.5f, 0.99f),
                timeoutMs = obj.optLong("timeoutMs", 20_000L).coerceAtLeast(1_000L),
                delayAfterMs = obj.optLong("delayAfterMs", 1_500L).coerceAtLeast(0L),
                tapXRatio = obj.optDouble("tapXRatio", 0.5).toFloat().coerceIn(0f, 1f),
                tapYRatio = obj.optDouble("tapYRatio", 0.5).toFloat().coerceIn(0f, 1f),
                waitMs = obj.optLong("waitMs", 3_000L).coerceAtLeast(100L),
                optional = obj.optBoolean("optional", false)
            )
        }
    }
}

/**
 * Global automation settings persisted in SharedPreferences.
 */
data class AutomationConfig(
    val targetPackage: String = "",
    val targetAppName: String = "",
    val launchWaitMs: Long = 10_000L,
    val lockScreenWhenDone: Boolean = true,
    val returnHomeWhenDone: Boolean = true,
    val pendingRunSinceMs: Long = 0L,
    val pendingProfileId: String = ScheduleEntry.DEFAULT_PROFILE_ID,
    val schedules: List<ScheduleEntry> = emptyList(),
    val profiles: List<TaskProfile> = emptyList(),
    val steps: List<TaskStep> = emptyList()
)

fun List<TaskProfile>.toProfilesJson(): String =
    JSONArray().apply { forEach { put(it.toJson()) } }.toString()

fun parseProfilesJson(json: String?): List<TaskProfile> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i -> TaskProfile.fromJson(arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())
}

fun List<ScheduleEntry>.toSchedulesJson(): String =
    JSONArray().apply { forEach { put(it.toJson()) } }.toString()

fun parseSchedulesJson(json: String?): List<ScheduleEntry> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i -> ScheduleEntry.fromJson(arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())
}

fun List<TaskStep>.toStepsJson(): String =
    JSONArray().apply { forEach { put(it.toJson()) } }.toString()

fun parseStepsJson(json: String?): List<TaskStep> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { i -> TaskStep.fromJson(arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())
}
