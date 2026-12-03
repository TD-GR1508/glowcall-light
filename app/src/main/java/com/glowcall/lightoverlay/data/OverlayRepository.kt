package com.glowcall.lightoverlay.data

import android.content.Context
import android.content.SharedPreferences
import com.glowcall.lightoverlay.model.OverlayConfig
import com.glowcall.lightoverlay.model.OverlayMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists overlay settings and broadcasts runtime state (service running / light active)
 * across Activity, Foreground Service, and Quick Settings Tile.
 */
class OverlayRepository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<OverlayConfig> = _config.asStateFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _lightEnabled = MutableStateFlow(false)
    val lightEnabled: StateFlow<Boolean> = _lightEnabled.asStateFlow()

    private fun loadConfig(): OverlayConfig {
        return OverlayConfig(
            mode = OverlayMode.fromId(prefs.getString(KEY_MODE, OverlayMode.RING_FRAME.id)),
            intensity = prefs.getFloat(KEY_INTENSITY, 0.85f).coerceIn(0.05f, 1f),
            kelvin = prefs.getInt(KEY_KELVIN, 3800).coerceIn(2500, 8000),
            hueDegrees = prefs.getFloat(KEY_HUE, 32f).coerceIn(0f, 360f),
            tintStrength = prefs.getFloat(KEY_TINT_STRENGTH, 0.08f).coerceIn(0f, 1f),
            thicknessDp = prefs.getFloat(KEY_THICKNESS_DP, 44f).coerceIn(16f, 110f),
            softness = prefs.getFloat(KEY_SOFTNESS, 0.55f).coerceIn(0f, 1f),
            showFloatingPill = prefs.getBoolean(KEY_SHOW_PILL, true),
            boostSystemBrightness = prefs.getBoolean(KEY_BOOST_BRIGHTNESS, true),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
            selectedPresetId = prefs.getString(KEY_PRESET_ID, "warm_studio") ?: "warm_studio"
        )
    }

    fun updateConfig(transform: (OverlayConfig) -> OverlayConfig) {
        val updated = transform(_config.value)
        _config.value = updated
        prefs.edit()
            .putString(KEY_MODE, updated.mode.id)
            .putFloat(KEY_INTENSITY, updated.intensity)
            .putInt(KEY_KELVIN, updated.kelvin)
            .putFloat(KEY_HUE, updated.hueDegrees)
            .putFloat(KEY_TINT_STRENGTH, updated.tintStrength)
            .putFloat(KEY_THICKNESS_DP, updated.thicknessDp)
            .putFloat(KEY_SOFTNESS, updated.softness)
            .putBoolean(KEY_SHOW_PILL, updated.showFloatingPill)
            .putBoolean(KEY_BOOST_BRIGHTNESS, updated.boostSystemBrightness)
            .putBoolean(KEY_KEEP_SCREEN_ON, updated.keepScreenOn)
            .putString(KEY_PRESET_ID, updated.selectedPresetId)
            .apply()
    }

    fun setServiceState(running: Boolean, lightOn: Boolean) {
        _serviceRunning.value = running
        _lightEnabled.value = lightOn
    }

    companion object {
        private const val PREFS_NAME = "glowcall_overlay_prefs"
        private const val KEY_MODE = "mode"
        private const val KEY_INTENSITY = "intensity"
        private const val KEY_KELVIN = "kelvin"
        private const val KEY_HUE = "hue"
        private const val KEY_TINT_STRENGTH = "tint_strength"
        private const val KEY_THICKNESS_DP = "thickness_dp"
        private const val KEY_SOFTNESS = "softness"
        private const val KEY_SHOW_PILL = "show_pill"
        private const val KEY_BOOST_BRIGHTNESS = "boost_brightness"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_PRESET_ID = "preset_id"

        @Volatile
        private var instance: OverlayRepository? = null

        fun getInstance(context: Context): OverlayRepository {
            return instance ?: synchronized(this) {
                instance ?: OverlayRepository(context).also { instance = it }
            }
        }
    }
}
