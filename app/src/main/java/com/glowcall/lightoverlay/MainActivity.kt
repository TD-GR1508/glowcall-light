package com.glowcall.lightoverlay

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.glowcall.lightoverlay.data.OverlayRepository
import com.glowcall.lightoverlay.databinding.ActivityMainBinding
import com.glowcall.lightoverlay.model.LightPreset
import com.glowcall.lightoverlay.model.LightPresets
import com.glowcall.lightoverlay.model.OverlayConfig
import com.glowcall.lightoverlay.model.OverlayMode
import com.glowcall.lightoverlay.overlay.LightOverlayService
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: OverlayRepository

    private var updatingUiProgrammatically = false
    private val presetChips = mutableMapOf<String, LinearLayout>()
    private lateinit var modeButtons: Map<OverlayMode, MaterialButton>

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        if (Settings.canDrawOverlays(this)) {
            LightOverlayService.start(this)
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshPermissionCards()
        if (Settings.canDrawOverlays(this)) {
            startOverlayWithNotificationCheck()
        }
    }

    private val writeSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshPermissionCards()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = OverlayRepository.getInstance(this)
        buildPresetButtons()
        wireControls()
        observeRepository()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionCards()
    }

    private fun buildPresetButtons() {
        val density = resources.displayMetrics.density
        val container = binding.presetsContainer
        container.removeAllViews()
        presetChips.clear()

        LightPresets.all.forEach { preset ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(
                    (10 * density).roundToInt(),
                    (8 * density).roundToInt(),
                    (10 * density).roundToInt(),
                    (8 * density).roundToInt()
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (8 * density).roundToInt()
                }
            }

            val swatch = View(this).apply {
                val size = (38 * density).roundToInt()
                layoutParams = LinearLayout.LayoutParams(size, size)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(preset.previewColor)
                    setStroke((2 * density).roundToInt(), Color.parseColor("#55FFFFFF"))
                }
            }

            val label = TextView(this).apply {
                text = preset.label
                textSize = 11f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                setPadding(0, (6 * density).roundToInt(), 0, 0)
            }

            item.addView(swatch)
            item.addView(label)
            item.setOnClickListener { applyPreset(preset) }

            container.addView(item)
            presetChips[preset.id] = item
        }
    }

    private fun applyPreset(preset: LightPreset) {
        repository.updateConfig {
            it.copy(
                kelvin = preset.kelvin,
                hueDegrees = preset.hueDegrees,
                tintStrength = preset.tintStrength,
                selectedPresetId = preset.id
            )
        }
    }

    private fun wireControls() {
        binding.btnGrantOverlay.setOnClickListener { openOverlayPermissionSettings() }
        binding.btnGrantBrightness.setOnClickListener { openWriteSettings() }

        binding.btnToggleOverlay.setOnClickListener {
            val running = repository.serviceRunning.value
            val lightOn = repository.lightEnabled.value
            when {
                !Settings.canDrawOverlays(this) -> {
                    Toast.makeText(
                        this,
                        "Please allow 'Display over other apps' first",
                        Toast.LENGTH_SHORT
                    ).show()
                    openOverlayPermissionSettings()
                }
                !running -> startOverlayWithNotificationCheck()
                lightOn -> LightOverlayService.stop(this)
                else -> LightOverlayService.toggleLight(this)
            }
        }

        modeButtons = mapOf(
            OverlayMode.RING_FRAME to binding.btnModeRing,
            OverlayMode.TOP_BAR to binding.btnModeTopBar,
            OverlayMode.TOP_BOTTOM_BARS to binding.btnModeTopBottom,
            OverlayMode.FULL_TINT to binding.btnModeFullTint
        )
        modeButtons.forEach { (mode, button) ->
            button.setOnClickListener {
                repository.updateConfig { it.copy(mode = mode) }
            }
        }

        binding.sliderIntensity.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            repository.updateConfig { it.copy(intensity = (value / 100f).coerceIn(0.1f, 1f)) }
        }

        binding.sliderKelvin.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            repository.updateConfig {
                it.copy(kelvin = value.roundToInt(), selectedPresetId = "custom")
            }
        }

        binding.sliderHue.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            repository.updateConfig {
                val bumpedTint = if (it.tintStrength < 0.15f) 0.35f else it.tintStrength
                it.copy(
                    hueDegrees = value,
                    tintStrength = bumpedTint,
                    selectedPresetId = "custom"
                )
            }
        }

        binding.sliderTintMix.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            repository.updateConfig {
                it.copy(tintStrength = (value / 100f).coerceIn(0f, 1f), selectedPresetId = "custom")
            }
        }

        binding.sliderThickness.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            repository.updateConfig { it.copy(thicknessDp = value) }
        }

        binding.sliderSoftness.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            repository.updateConfig { it.copy(softness = (value / 100f).coerceIn(0f, 1f)) }
        }

        binding.switchFloatingPill.setOnCheckedChangeListener { _, checked ->
            if (updatingUiProgrammatically) return@setOnCheckedChangeListener
            repository.updateConfig { it.copy(showFloatingPill = checked) }
        }

        binding.switchHardwareBoost.setOnCheckedChangeListener { _, checked ->
            if (updatingUiProgrammatically) return@setOnCheckedChangeListener
            repository.updateConfig { it.copy(boostSystemBrightness = checked) }
            if (checked && !Settings.System.canWrite(this)) {
                openWriteSettings()
            }
        }

        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, checked ->
            if (updatingUiProgrammatically) return@setOnCheckedChangeListener
            repository.updateConfig { it.copy(keepScreenOn = checked) }
        }
    }

    private fun observeRepository() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    repository.config.collect { cfg ->
                        renderConfig(cfg)
                    }
                }
                launch {
                    repository.serviceRunning.collect {
                        renderServiceStatus(
                            running = repository.serviceRunning.value,
                            lightOn = repository.lightEnabled.value
                        )
                    }
                }
                launch {
                    repository.lightEnabled.collect {
                        renderServiceStatus(
                            running = repository.serviceRunning.value,
                            lightOn = repository.lightEnabled.value
                        )
                    }
                }
            }
        }
    }

    private fun renderConfig(cfg: OverlayConfig) {
        updatingUiProgrammatically = true
        try {
            val selectedBg = Color.parseColor("#2A3244")
            val unselectedBg = Color.TRANSPARENT
            val activeAccent = ContextCompat.getColor(this, R.color.accent_amber)
            val subtleStroke = ContextCompat.getColor(this, R.color.stroke_subtle)
            val primaryText = ContextCompat.getColor(this, R.color.text_primary)

            modeButtons.forEach { (mode, button) ->
                val selected = mode == cfg.mode
                button.backgroundTintList = ColorStateList.valueOf(if (selected) selectedBg else unselectedBg)
                button.strokeColor = ColorStateList.valueOf(if (selected) activeAccent else subtleStroke)
                button.setTextColor(if (selected) activeAccent else primaryText)
            }

            binding.sliderIntensity.value = (cfg.intensity * 100f).coerceIn(10f, 100f)
            binding.tvIntensityValue.text = "${(cfg.intensity * 100f).roundToInt()}%"

            val snappedKelvin = ((((cfg.kelvin - 2500) / 100f).roundToInt() * 100) + 2500)
                .coerceIn(2500, 8000)
            binding.sliderKelvin.value = snappedKelvin.toFloat()
            binding.tvKelvinValue.text = "${snappedKelvin}K"

            binding.sliderHue.value = cfg.hueDegrees.coerceIn(0f, 360f)
            binding.tvHueValue.text = "${cfg.hueDegrees.roundToInt()}°"

            binding.sliderTintMix.value = (cfg.tintStrength * 100f).coerceIn(0f, 100f)
            binding.tvTintMixValue.text = "${(cfg.tintStrength * 100f).roundToInt()}%"

            binding.sliderThickness.value = cfg.thicknessDp.coerceIn(16f, 110f)
            binding.tvThicknessValue.text = "${cfg.thicknessDp.roundToInt()} dp"

            binding.sliderSoftness.value = (cfg.softness * 100f).coerceIn(0f, 100f)
            binding.tvSoftnessValue.text = "${(cfg.softness * 100f).roundToInt()}%"

            binding.geometryControls.visibility =
                if (cfg.mode == OverlayMode.FULL_TINT) View.GONE else View.VISIBLE

            binding.swatchCurrentColor.backgroundTintList =
                ColorStateList.valueOf(cfg.resolvedRgb())

            binding.switchFloatingPill.isChecked = cfg.showFloatingPill
            binding.switchHardwareBoost.isChecked = cfg.boostSystemBrightness
            binding.switchKeepScreenOn.isChecked = cfg.keepScreenOn

            // Highlight selected preset chip.
            val density = resources.displayMetrics.density
            presetChips.forEach { (id, layout) ->
                val selected = id == cfg.selectedPresetId
                layout.background = GradientDrawable().apply {
                    cornerRadius = 14 * density
                    setColor(
                        if (selected) Color.parseColor("#2A3244") else Color.TRANSPARENT
                    )
                    if (selected) {
                        setStroke(
                            (1.5f * density).roundToInt(),
                            ContextCompat.getColor(this@MainActivity, R.color.accent_amber)
                        )
                    }
                }
            }

            // Update the live preview phone frame.
            binding.previewLightView.updateState(cfg, active = true)
        } finally {
            updatingUiProgrammatically = false
        }
    }

    private fun renderServiceStatus(running: Boolean, lightOn: Boolean) {
        val btn: MaterialButton = binding.btnToggleOverlay
        when {
            running && lightOn -> {
                btn.text = getString(R.string.btn_stop_light)
                btn.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.surface_elevated)
                )
                btn.setTextColor(ContextCompat.getColor(this, R.color.accent_amber))
                binding.statusSubtitle.text = getString(R.string.status_running)
                binding.statusBadge.text = "ACTIVE"
                binding.statusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_active))
            }
            running -> {
                btn.text = getString(R.string.btn_start_light)
                btn.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.accent_amber)
                )
                btn.setTextColor(ContextCompat.getColor(this, R.color.bg_studio))
                binding.statusSubtitle.text = getString(R.string.status_paused)
                binding.statusBadge.text = "PAUSED"
                binding.statusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_warning))
            }
            else -> {
                btn.text = getString(R.string.btn_start_light)
                btn.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.accent_amber)
                )
                btn.setTextColor(ContextCompat.getColor(this, R.color.bg_studio))
                binding.statusSubtitle.text = getString(R.string.status_stopped)
                binding.statusBadge.text = "OFF"
                binding.statusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_inactive))
            }
        }
    }

    private fun refreshPermissionCards() {
        val hasOverlay = Settings.canDrawOverlays(this)
        binding.cardOverlayPermission.visibility = if (hasOverlay) View.GONE else View.VISIBLE

        val hasWriteSettings = Settings.System.canWrite(this)
        binding.cardBrightnessPermission.visibility =
            if (hasWriteSettings) View.GONE else View.VISIBLE
    }

    private fun startOverlayWithNotificationCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        LightOverlayService.start(this)
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun openWriteSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:$packageName")
        )
        writeSettingsLauncher.launch(intent)
    }
}
