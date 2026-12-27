package com.example.bossscheduler.automation

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import com.example.bossscheduler.data.BossRepository
import com.example.bossscheduler.model.StepType
import com.example.bossscheduler.model.TaskStep
import com.example.bossscheduler.vision.TemplateMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Executes the configured game automation workflow sequentially using BossAccessibilityService.
 */
object TaskRunner {

    private const val TAG = "TaskRunner"
    private const val SCREENSHOT_POLL_INTERVAL_MS = 1_100L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var currentJob: Job? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    fun start(
        context: Context,
        triggerSource: String,
        profileId: String? = null
    ): Boolean {
        val appContext = context.applicationContext
        val repo = BossRepository(appContext)
        val service = BossAccessibilityService.instance

        if (isRunning) {
            Log.i(TAG, "Task already running, ignoring trigger=$triggerSource")
            return false
        }
        if (service == null) {
            repo.saveLastRunLog("${timestamp()} Skipped ($triggerSource): Accessibility service is OFF.")
            return false
        }

        val config = repo.loadConfig()
        val profile = repo.getProfile(profileId)
        if (config.targetPackage.isBlank()) {
            repo.saveLastRunLog("${timestamp()} Skipped ($triggerSource): No target game selected.")
            return false
        }

        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(config.targetPackage)
        if (launchIntent == null) {
            repo.saveLastRunLog("${timestamp()} Failed ($triggerSource): Cannot launch ${config.targetPackage}.")
            return false
        }

        isRunning = true
        repo.clearPendingRun()

        currentJob = scope.launch {
            val summary = StringBuilder("${timestamp()} [$triggerSource] ")
            try {
                Log.i(TAG, "Launching ${config.targetPackage}")
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                appContext.startActivity(launchIntent)

                delay(config.launchWaitMs)

                var completedSteps = 0
                var skippedSteps = 0

                for ((index, step) in profile.steps.withIndex()) {
                    Log.i(TAG, "[${profile.name}] Step ${index + 1}/${profile.steps.size}: ${step.name} (${step.type})")
                    val ok = executeStep(service, repo, step)
                    if (ok) {
                        completedSteps++
                        if (step.delayAfterMs > 0L) delay(step.delayAfterMs)
                    } else if (step.optional) {
                        skippedSteps++
                        Log.i(TAG, "Optional step '${step.name}' skipped.")
                    } else {
                        summary.append("Stopped at step '${step.name}' (not found/failed).")
                        finishAndExit(service, config.returnHomeWhenDone, config.lockScreenWhenDone)
                        repo.saveLastRunLog(summary.toString())
                        return@launch
                    }
                }

                summary.append("[${profile.name}] Done! $completedSteps completed")
                if (skippedSteps > 0) summary.append(", $skippedSteps skipped")
                summary.append(".")

                finishAndExit(service, config.returnHomeWhenDone, config.lockScreenWhenDone)
                repo.saveLastRunLog(summary.toString())
            } catch (_: CancellationException) {
                summary.append("Cancelled by user.")
                repo.saveLastRunLog(summary.toString())
            } catch (t: Throwable) {
                Log.e(TAG, "Unexpected automation error", t)
                summary.append("Error: ${t.message ?: t.javaClass.simpleName}")
                repo.saveLastRunLog(summary.toString())
            } finally {
                isRunning = false
                currentJob = null
            }
        }
        return true
    }

    fun stop(reason: String = "Stopped manually") {
        Log.i(TAG, "Stopping TaskRunner: $reason")
        currentJob?.cancel()
        currentJob = null
        isRunning = false
    }

    private suspend fun executeStep(
        service: BossAccessibilityService,
        repo: BossRepository,
        step: TaskStep
    ): Boolean {
        return when (step.type) {
            StepType.WAIT_MS -> {
                delay(step.waitMs)
                true
            }

            StepType.PRESS_BACK -> {
                service.pressBack()
            }

            StepType.TAP_POSITION -> {
                val dm = service.resources.displayMetrics
                val x = dm.widthPixels * step.tapXRatio
                val y = dm.heightPixels * step.tapYRatio
                service.tap(x, y)
            }

            StepType.FIND_AND_TAP, StepType.WAIT_FOR_TEMPLATE -> {
                val template = repo.loadTemplateBitmap(step.templateFileName) ?: run {
                    Log.w(TAG, "Missing template bitmap for step '${step.name}'")
                    return false
                }
                try {
                    val found = waitForTemplate(service, template, step.threshold, step.timeoutMs)
                        ?: return false
                    if (step.type == StepType.FIND_AND_TAP) {
                        service.tap(found.first.toFloat(), found.second.toFloat())
                    } else {
                        true
                    }
                } finally {
                    template.recycle()
                }
            }
        }
    }

    private suspend fun waitForTemplate(
        service: BossAccessibilityService,
        template: Bitmap,
        threshold: Float,
        timeoutMs: Long
    ): Pair<Int, Int>? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val screen = service.captureScreen()
            if (screen != null) {
                try {
                    val match = TemplateMatcher.findTemplate(screen, template, threshold)
                    if (match != null) {
                        Log.i(TAG, "Matched template at (${match.centerX}, ${match.centerY}) conf=${match.confidence}")
                        return match.centerX to match.centerY
                    }
                } finally {
                    screen.recycle()
                }
            }
            delay(SCREENSHOT_POLL_INTERVAL_MS)
        }
        return null
    }

    private suspend fun finishAndExit(
        service: BossAccessibilityService,
        returnHome: Boolean,
        lockScreen: Boolean
    ) {
        if (returnHome) {
            delay(500L)
            service.goHome()
            delay(600L)
        }
        if (lockScreen) {
            service.lockScreen()
        }
    }

    private fun timestamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
}
