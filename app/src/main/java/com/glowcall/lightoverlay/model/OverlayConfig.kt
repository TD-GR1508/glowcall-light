package com.glowcall.lightoverlay.model

import com.glowcall.lightoverlay.util.ColorMath

enum class OverlayMode(val id: String) {
    RING_FRAME("ring_frame"),
    TOP_BAR("top_bar"),
    TOP_BOTTOM_BARS("top_bottom_bars"),
    FULL_TINT("full_tint");

    companion object {
        fun fromId(id: String?): OverlayMode =
            entries.firstOrNull { it.id == id } ?: RING_FRAME
    }
}

data class LightPreset(
    val id: String,
    val label: String,
    val kelvin: Int,
    val hueDegrees: Float,
    val tintStrength: Float,
    val previewColor: Int
)

object LightPresets {
    val all: List<LightPreset> = listOf(
        LightPreset(
            id = "warm_studio",
            label = "Warm Studio",
            kelvin = 3500,
            hueDegrees = 32f,
            tintStrength = 0.08f,
            previewColor = ColorMath.computeLightRgb(3500, 32f, 0.08f)
        ),
        LightPreset(
            id = "daylight",
            label = "Daylight",
            kelvin = 5500,
            hueDegrees = 45f,
            tintStrength = 0.0f,
            previewColor = ColorMath.computeLightRgb(5500, 45f, 0.0f)
        ),
        LightPreset(
            id = "cool_white",
            label = "Cool Ring",
            kelvin = 7000,
            hueDegrees = 210f,
            tintStrength = 0.08f,
            previewColor = ColorMath.computeLightRgb(7000, 210f, 0.08f)
        ),
        LightPreset(
            id = "soft_peach",
            label = "Soft Peach",
            kelvin = 3200,
            hueDegrees = 20f,
            tintStrength = 0.28f,
            previewColor = ColorMath.computeLightRgb(3200, 20f, 0.28f)
        ),
        LightPreset(
            id = "beauty_pink",
            label = "Beauty Pink",
            kelvin = 4500,
            hueDegrees = 338f,
            tintStrength = 0.25f,
            previewColor = ColorMath.computeLightRgb(4500, 338f, 0.25f)
        ),
        LightPreset(
            id = "sunset_amber",
            label = "Sunset Glow",
            kelvin = 2700,
            hueDegrees = 26f,
            tintStrength = 0.40f,
            previewColor = ColorMath.computeLightRgb(2700, 26f, 0.40f)
        )
    )
}

data class OverlayConfig(
    val mode: OverlayMode = OverlayMode.RING_FRAME,
    val intensity: Float = 0.85f,          // 0.10f .. 1.00f
    val kelvin: Int = 3800,                // 2500 .. 8000
    val hueDegrees: Float = 32f,           // 0f .. 360f
    val tintStrength: Float = 0.08f,       // 0.0f .. 1.0f
    val thicknessDp: Float = 44f,          // 16f .. 110f
    val softness: Float = 0.55f,           // 0.0f .. 1.0f
    val showFloatingPill: Boolean = true,
    val boostSystemBrightness: Boolean = true,
    val keepScreenOn: Boolean = true,
    val selectedPresetId: String = "warm_studio"
) {
    /** Base RGB (alpha = 0xFF) resolved from Kelvin + optional custom color tint. */
    fun resolvedRgb(): Int = ColorMath.computeLightRgb(kelvin, hueDegrees, tintStrength)

    /** Maximum alpha appropriate for the selected mode so video calls stay visible. */
    fun effectiveAlpha(): Float {
        val clamped = intensity.coerceIn(0.05f, 1.0f)
        return when (mode) {
            OverlayMode.RING_FRAME,
            OverlayMode.TOP_BAR,
            OverlayMode.TOP_BOTTOM_BARS -> (0.25f + clamped * 0.75f).coerceIn(0.25f, 1.0f)
            // Keep full-screen tint translucent so the call video underneath remains clearly visible.
            OverlayMode.FULL_TINT -> (0.08f + clamped * 0.52f).coerceIn(0.08f, 0.60f)
        }
    }
}
