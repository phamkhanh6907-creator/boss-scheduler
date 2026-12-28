package com.example.bossscheduler.ui

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.bossscheduler.R
import com.example.bossscheduler.automation.BossAccessibilityService
import com.example.bossscheduler.automation.TaskRunner
import com.example.bossscheduler.data.BossRepository
import com.example.bossscheduler.databinding.ActivityMainBinding
import com.example.bossscheduler.model.ScheduleEntry
import com.example.bossscheduler.model.StepType
import com.example.bossscheduler.model.TaskProfile
import com.example.bossscheduler.model.TaskStep
import com.example.bossscheduler.scheduler.AlarmScheduler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: BossRepository

    private var pendingStepType: StepType? = null
    private var pendingStepName: String = ""
    private var pendingPickMode: String = "CROP"
    private var selectedProfileId: String = ScheduleEntry.DEFAULT_PROFILE_ID

    private val uiHandler = Handler(Looper.getMainLooper())
    private val statusRefresher = object : Runnable {
        override fun run() {
            refreshStatusCard()
            uiHandler.postDelayed(this, 1_500L)
        }
    }

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional */ }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            if (pendingPickMode == "TAP_PICKER") {
                val intent = Intent(this, TapPositionPickerActivity::class.java).apply {
                    putExtra(TapPositionPickerActivity.EXTRA_IMAGE_URI, uri.toString())
                }
                tapPickerLauncher.launch(intent)
            } else {
                val intent = Intent(this, TemplateCropActivity::class.java).apply {
                    putExtra(TemplateCropActivity.EXTRA_IMAGE_URI, uri.toString())
                }
                cropTemplateLauncher.launch(intent)
            }
        }
    }

    private val tapPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val xs = result.data?.getFloatArrayExtra(TapPositionPickerActivity.EXTRA_XS) ?: return@registerForActivityResult
            val ys = result.data?.getFloatArrayExtra(TapPositionPickerActivity.EXTRA_YS) ?: return@registerForActivityResult
            val newSteps = xs.indices.map { i ->
                TaskStep(
                    name = "Auto-Tap #${i + 1} (${(xs[i] * 100).toInt()}%, ${(ys[i] * 100).toInt()}%)",
                    type = StepType.TAP_POSITION,
                    tapXRatio = xs[i],
                    tapYRatio = ys[i],
                    delayAfterMs = 1_000L
                )
            }
            val profiles = repo.loadConfig().profiles.map { profile ->
                if (profile.id == selectedProfileId) {
                    profile.copy(steps = profile.steps + newSteps)
                } else {
                    profile
                }
            }
            repo.saveProfiles(profiles)
            renderSteps()
            Toast.makeText(this, "Added ${newSteps.size} auto-click taps!", Toast.LENGTH_SHORT).show()
        }
    }

    private val cropTemplateLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val fileName = result.data?.getStringExtra(TemplateCropActivity.EXTRA_TEMPLATE_FILE)
            val type = pendingStepType ?: StepType.FIND_AND_TAP
            if (!fileName.isNullOrBlank()) {
                val newStep = TaskStep(
                    name = pendingStepName.ifBlank {
                        if (type == StepType.FIND_AND_TAP) "Find & Tap Button" else "Wait for UI"
                    },
                    type = type,
                    templateFileName = fileName,
                    threshold = 0.85f,
                    timeoutMs = 20_000L,
                    delayAfterMs = 1_500L
                )
                addSimpleStep(newStep)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        repo = BossRepository(this)

        requestNotificationPermissionIfNeeded()
        setupControls()
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        refreshStatusCard()
        uiHandler.post(statusRefresher)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(statusRefresher)
        super.onPause()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun setupControls() {
        binding.btnEnableService.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(
                this,
                "Find 'BossScheduler' and turn it ON.",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnRunNow.setOnClickListener {
            if (!BossAccessibilityService.isEnabled()) {
                Toast.makeText(this, "Turn on Accessibility Service first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (repo.loadConfig().targetPackage.isBlank()) {
                Toast.makeText(this, "Choose your target game first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val started = TaskRunner.start(this, "Manual", selectedProfileId)
            if (started) {
                Toast.makeText(this, "Launching game task…", Toast.LENGTH_SHORT).show()
            }
            refreshStatusCard()
        }

        binding.btnStopNow.setOnClickListener {
            TaskRunner.stop("Stopped by user")
            refreshStatusCard()
        }

        binding.btnPickGame.setOnClickListener {
            showAppPickerDialog()
        }

        binding.swReturnHome.setOnCheckedChangeListener { _, isChecked ->
            val cfg = repo.loadConfig()
            repo.saveOptions(cfg.launchWaitMs, isChecked, cfg.lockScreenWhenDone)
        }

        binding.swLockScreen.setOnCheckedChangeListener { _, isChecked ->
            val cfg = repo.loadConfig()
            repo.saveOptions(cfg.launchWaitMs, cfg.returnHomeWhenDone, isChecked)
        }

        binding.btnAddSchedule.setOnClickListener {
            showAddScheduleDialog()
        }

        binding.btnAddStep.setOnClickListener {
            showAddStepDialog()
        }

        binding.btnSelectProfile.setOnClickListener {
            showSelectProfileDialog()
        }

        binding.btnNewProfile.setOnClickListener {
            showNewProfileDialog()
        }

        binding.btnDeleteProfile.setOnClickListener {
            deleteCurrentProfile()
        }
    }

    private fun renderAll() {
        val cfg = repo.loadConfig()
        binding.tvTargetGame.text = if (cfg.targetAppName.isNotBlank()) {
            "${cfg.targetAppName} (${cfg.targetPackage})"
        } else {
            "Not selected"
        }
        binding.swReturnHome.isChecked = cfg.returnHomeWhenDone
        binding.swLockScreen.isChecked = cfg.lockScreenWhenDone

        val activeProfile = cfg.profiles.firstOrNull { it.id == selectedProfileId } ?: cfg.profiles.first()
        selectedProfileId = activeProfile.id
        binding.btnSelectProfile.text = "Task: ${activeProfile.name}"
        refreshStatusCard()
        renderSchedules()
        renderSteps()
    }

    private fun refreshStatusCard() {
        val enabled = BossAccessibilityService.isEnabled()
        val running = TaskRunner.isRunning
        binding.tvServiceStatus.text = when {
            running -> "Status: RUNNING…"
            enabled -> "Accessibility Service: ON"
            else -> "Accessibility Service: OFF"
        }
        binding.tvLastLog.text = repo.getLastRunLog()
        binding.btnStopNow.visibility = if (running) View.VISIBLE else View.GONE
    }

    private fun showAppPickerDialog() {
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = packageManager.queryIntentActivities(intent, 0)
            .map { info ->
                val label = info.loadLabel(packageManager).toString()
                val pkg = info.activityInfo.packageName
                label to pkg
            }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }

        if (apps.isEmpty()) {
            Toast.makeText(this, "No launchable apps found.", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = apps.map { it.first }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Choose Target Game")
            .setItems(labels) { _, which ->
                val (appName, pkg) = apps[which]
                repo.saveTargetApp(pkg, appName)
                binding.tvTargetGame.text = "$appName ($pkg)"
            }
            .show()
    }

    private fun showAddScheduleDialog() {
        val profiles = repo.loadConfig().profiles
        TimePickerDialog(
            this,
            { _, hour, minute ->
                if (profiles.size == 1) {
                    saveNewSchedule(hour, minute, profiles.first().id)
                } else {
                    val names = profiles.map { it.name }.toTypedArray()
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Which task should run at ${String.format("%02d:%02d", hour, minute)}?")
                        .setItems(names) { _, which ->
                            saveNewSchedule(hour, minute, profiles[which].id)
                        }
                        .show()
                }
            },
            12,
            0,
            true
        ).show()
    }

    private fun saveNewSchedule(hour: Int, minute: Int, profileId: String) {
        val list = repo.loadConfig().schedules.toMutableList()
        val entry = ScheduleEntry(hour = hour, minute = minute, enabled = true, profileId = profileId)
        list.add(entry)
        list.sortWith(compareBy({ it.hour }, { it.minute }))
        repo.saveSchedules(list)
        AlarmScheduler.schedule(this, entry)
        renderSchedules()
        Toast.makeText(this, "Scheduled daily at ${entry.formatTime()}", Toast.LENGTH_SHORT).show()
    }

    private fun showSelectProfileDialog() {
        val profiles = repo.loadConfig().profiles
        val names = profiles.map { "${it.name} (${it.steps.size} steps)" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Choose Task Profile to Edit")
            .setItems(names) { _, which ->
                selectedProfileId = profiles[which].id
                binding.btnSelectProfile.text = "Task: ${profiles[which].name}"
                renderSteps()
            }
            .show()
    }

    private fun showNewProfileDialog() {
        val input = EditText(this).apply {
            hint = "e.g. Morning Boss, Daily Claim"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("New Task Profile")
            .setView(wrapDialogInput(input))
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim().ifBlank { "New Task" }
                val profiles = repo.loadConfig().profiles.toMutableList()
                val newProfile = TaskProfile(name = name)
                profiles.add(newProfile)
                repo.saveProfiles(profiles)
                selectedProfileId = newProfile.id
                binding.btnSelectProfile.text = "Task: ${newProfile.name}"
                renderSteps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteCurrentProfile() {
        val profiles = repo.loadConfig().profiles.toMutableList()
        if (profiles.size <= 1) {
            Toast.makeText(this, "You need at least one task profile.", Toast.LENGTH_SHORT).show()
            return
        }
        val current = profiles.firstOrNull { it.id == selectedProfileId } ?: return
        current.steps.forEach { repo.deleteTemplate(it.templateFileName) }
        profiles.removeAll { it.id == current.id }
        repo.saveProfiles(profiles)
        selectedProfileId = profiles.first().id
        binding.btnSelectProfile.text = "Task: ${profiles.first().name}"
        renderSchedules()
        renderSteps()
    }

    private fun renderSchedules() {
        binding.llSchedules.removeAllViews()
        val cfg = repo.loadConfig()
        val schedules = cfg.schedules
        val profileNames = cfg.profiles.associate { it.id to it.name }
        if (schedules.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No daily times added yet."
                alpha = 0.6f
                setPadding(0, 8, 0, 8)
            }
            binding.llSchedules.addView(empty)
            return
        }

        val inflater = LayoutInflater.from(this)
        schedules.forEach { entry ->
            val row = inflater.inflate(R.layout.item_schedule, binding.llSchedules, false)
            row.findViewById<TextView>(R.id.tvScheduleTime).text = entry.formatTime()
            row.findViewById<TextView>(R.id.tvScheduleProfile).text =
                profileNames[entry.profileId] ?: "Default Task"

            val sw = row.findViewById<MaterialSwitch>(R.id.swScheduleEnabled)
            sw.isChecked = entry.enabled
            sw.setOnCheckedChangeListener { _, isChecked ->
                val updated = repo.loadConfig().schedules.map {
                    if (it.id == entry.id) it.copy(enabled = isChecked) else it
                }
                repo.saveSchedules(updated)
                if (isChecked) {
                    AlarmScheduler.schedule(this, entry.copy(enabled = true))
                } else {
                    AlarmScheduler.cancel(this, entry.id)
                }
            }

            row.findViewById<ImageButton>(R.id.btnDeleteSchedule).setOnClickListener {
                AlarmScheduler.cancel(this, entry.id)
                val updated = repo.loadConfig().schedules.filterNot { it.id == entry.id }
                repo.saveSchedules(updated)
                renderSchedules()
            }

            binding.llSchedules.addView(row)
        }
    }

    private fun showAddStepDialog() {
        val options = arrayOf(
            "Auto-Click: Tap 1-6+ Places on Screenshot",
            "Find & Tap Button (Crop Image)",
            "Wait for UI / Boss Result (Crop Image)",
            "Wait Fixed Seconds",
            "Tap Screen Position (%)",
            "Press Back Button"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Add Task Step")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        pendingPickMode = "TAP_PICKER"
                        pickImageLauncher.launch("image/*")
                    }
                    1 -> promptStepNameAndPickImage(StepType.FIND_AND_TAP)
                    2 -> promptStepNameAndPickImage(StepType.WAIT_FOR_TEMPLATE)
                    3 -> promptWaitSeconds()
                    4 -> promptTapPosition()
                    5 -> addSimpleStep(TaskStep(name = "Press Back", type = StepType.PRESS_BACK))
                }
            }
            .show()
    }

    private fun promptStepNameAndPickImage(type: StepType) {
        val input = EditText(this).apply {
            hint = if (type == StepType.FIND_AND_TAP) "e.g. Tap Boss Icon" else "e.g. Wait for Victory"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Step Name")
            .setView(wrapDialogInput(input))
            .setPositiveButton("Pick Screenshot") { _, _ ->
                pendingPickMode = "CROP"
                pendingStepType = type
                pendingStepName = input.text.toString().trim()
                pickImageLauncher.launch("image/*")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptWaitSeconds() {
        val input = EditText(this).apply {
            hint = "Seconds (e.g. 5)"
            setText("5")
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Wait Duration (seconds)")
            .setView(wrapDialogInput(input))
            .setPositiveButton("Add") { _, _ ->
                val sec = input.text.toString().toLongOrNull()?.coerceIn(1L, 600L) ?: 5L
                addSimpleStep(
                    TaskStep(
                        name = "Wait ${sec}s",
                        type = StepType.WAIT_MS,
                        waitMs = sec * 1_000L,
                        delayAfterMs = 0L
                    )
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptTapPosition() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
        }
        val xInput = EditText(this).apply {
            hint = "X percent (0 - 100)"
            setText("50")
        }
        val yInput = EditText(this).apply {
            hint = "Y percent (0 - 100)"
            setText("50")
        }
        container.addView(xInput)
        container.addView(yInput)

        MaterialAlertDialogBuilder(this)
            .setTitle("Tap Screen Position (%)")
            .setView(container)
            .setPositiveButton("Add") { _, _ ->
                val xPct = (xInput.text.toString().toFloatOrNull() ?: 50f).coerceIn(0f, 100f)
                val yPct = (yInput.text.toString().toFloatOrNull() ?: 50f).coerceIn(0f, 100f)
                addSimpleStep(
                    TaskStep(
                        name = "Tap (${xPct.toInt()}%, ${yPct.toInt()}%)",
                        type = StepType.TAP_POSITION,
                        tapXRatio = xPct / 100f,
                        tapYRatio = yPct / 100f
                    )
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addSimpleStep(step: TaskStep) {
        val profiles = repo.loadConfig().profiles.map { profile ->
            if (profile.id == selectedProfileId) {
                profile.copy(steps = profile.steps + step)
            } else {
                profile
            }
        }
        repo.saveProfiles(profiles)
        renderSteps()
    }

    private fun renderSteps() {
        binding.llSteps.removeAllViews()
        val steps = repo.getProfile(selectedProfileId).steps
        if (steps.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No task steps added yet."
                alpha = 0.6f
                setPadding(0, 8, 0, 8)
            }
            binding.llSteps.addView(empty)
            return
        }

        val inflater = LayoutInflater.from(this)
        steps.forEachIndexed { idx, step ->
            val row = inflater.inflate(R.layout.item_step, binding.llSteps, false)
            row.findViewById<TextView>(R.id.tvStepName).text = "${idx + 1}. ${step.name}"
            row.findViewById<TextView>(R.id.tvStepDetail).text = when (step.type) {
                StepType.FIND_AND_TAP -> "Find & tap image (timeout ${step.timeoutMs / 1000}s)"
                StepType.WAIT_FOR_TEMPLATE -> "Wait for image (timeout ${step.timeoutMs / 1000}s)"
                StepType.WAIT_MS -> "Delay ${step.waitMs / 1000}s"
                StepType.TAP_POSITION -> "Tap at ${(step.tapXRatio * 100).toInt()}%, ${(step.tapYRatio * 100).toInt()}%"
                StepType.PRESS_BACK -> "Press Android Back"
            }

            val thumb = row.findViewById<ImageView>(R.id.ivStepThumb)
            val bmp = repo.loadTemplateBitmap(step.templateFileName)
            if (bmp != null) {
                thumb.setImageBitmap(bmp)
                thumb.visibility = View.VISIBLE
            } else {
                thumb.visibility = View.GONE
            }

            row.findViewById<ImageButton>(R.id.btnDeleteStep).setOnClickListener {
                repo.deleteTemplate(step.templateFileName)
                val profiles = repo.loadConfig().profiles.map { profile ->
                    if (profile.id == selectedProfileId) {
                        profile.copy(steps = profile.steps.filterNot { it.id == step.id })
                    } else {
                        profile
                    }
                }
                repo.saveProfiles(profiles)
                renderSteps()
            }

            binding.llSteps.addView(row)
        }
    }

    private fun wrapDialogInput(view: View): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(view)
        }
}
