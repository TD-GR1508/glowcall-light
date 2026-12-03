package com.glowcall.lightoverlay.overlay

import android.content.Context
import android.provider.Settings
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Temporarily boosts system screen brightness when the call light turns on
 * (if WRITE_SETTINGS is granted) and restores the user's original settings afterward.
 */
class BrightnessController(private val context: Context) {

    private var savedMode: Int? = null
    private var savedBrightness: Int? = null
    private var hasOverridden = false

    fun canWriteSystemBrightness(): Boolean = Settings.System.canWrite(context)

    fun applyBoost(intensity: Float) {
        if (!canWriteSystemBrightness()) return
        val resolver = context.contentResolver

        try {
            if (!hasOverridden) {
                savedMode = Settings.System.getInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                )
                savedBrightness = Settings.System.getInt(
                    resolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    128
                )
                hasOverridden = true
            }

            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )

            // Map intensity [0.1..1.0] to a bright range [165..255], never lowering below user's current level.
            val target = (165f + 90f * intensity.coerceIn(0f, 1f)).roundToInt().coerceIn(1, 255)
            val floor = savedBrightness ?: 0
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS,
                max(target, floor)
            )
        } catch (_: SecurityException) {
            // Permission may be revoked externally; fail silently without crashing the service.
        }
    }

    fun restoreOriginal() {
        if (!hasOverridden || !canWriteSystemBrightness()) {
            clearSaved()
            return
        }

        val resolver = context.contentResolver
        try {
            savedBrightness?.let { brightness ->
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, brightness)
            }
            savedMode?.let { mode ->
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
            }
        } catch (_: SecurityException) {
            // Ignore if revoked during teardown.
        } finally {
            clearSaved()
        }
    }

    private fun clearSaved() {
        savedMode = null
        savedBrightness = null
        hasOverridden = false
    }
}
