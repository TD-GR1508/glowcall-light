package com.glowcall.lightoverlay.util

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin color temperature and tint math (no Android framework dependencies)
 * for computing natural video-call lighting colors.
 */
object ColorMath {

    /**
     * Converts a correlated color temperature in Kelvin [2500, 8000] to an opaque ARGB color.
     */
    fun kelvinToRgb(kelvin: Int): Int {
        val temp = kelvin.coerceIn(1500, 12000) / 100.0

        val red: Double
        val green: Double
        val blue: Double

        if (temp <= 66.0) {
            red = 255.0
            green = (99.4708025861 * ln(temp) - 161.1195681661).coerceIn(0.0, 255.0)
            blue = if (temp <= 19.0) {
                0.0
            } else {
                (138.5177312231 * ln(temp - 10.0) - 305.0447927307).coerceIn(0.0, 255.0)
            }
        } else {
            red = (329.698727446 * (temp - 60.0).pow(-0.1332047592)).coerceIn(0.0, 255.0)
            green = (288.1221695283 * (temp - 60.0).pow(-0.0755148492)).coerceIn(0.0, 255.0)
            blue = 255.0
        }

        return argb(255, red.roundToInt(), green.roundToInt(), blue.roundToInt())
    }

    /**
     * Converts HSV (hue [0, 360), saturation [0, 1], value [0, 1]) to opaque ARGB.
     */
    fun hsvToRgb(hueDegrees: Float, saturation: Float, value: Float): Int {
        val h = ((hueDegrees % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)

        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        return argb(
            255,
            ((r1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((g1 + m) * 255f).roundToInt().coerceIn(0, 255),
            ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        )
    }

    /**
     * Computes the final opaque light RGB by blending the Kelvin base white with a
     * vibrant custom hue tint according to [tintStrength] in [0, 1].
     */
    fun computeLightRgb(kelvin: Int, hueDegrees: Float, tintStrength: Float): Int {
        val base = kelvinToRgb(kelvin)
        val strength = tintStrength.coerceIn(0f, 1f)
        if (strength <= 0.001f) return base

        val tintRgb = hsvToRgb(hueDegrees, saturation = 0.85f, value = 1.0f)
        return lerpRgb(base, tintRgb, strength)
    }

    fun lerpRgb(colorA: Int, colorB: Int, fraction: Float): Int {
        val t = fraction.coerceIn(0f, 1f)
        val rA = (colorA ushr 16) and 0xFF
        val gA = (colorA ushr 8) and 0xFF
        val bA = colorA and 0xFF

        val rB = (colorB ushr 16) and 0xFF
        val gB = (colorB ushr 8) and 0xFF
        val bB = colorB and 0xFF

        val r = (rA + (rB - rA) * t).roundToInt().coerceIn(0, 255)
        val g = (gA + (gB - gA) * t).roundToInt().coerceIn(0, 255)
        val b = (bA + (bB - bA) * t).roundToInt().coerceIn(0, 255)
        return argb(255, r, g, b)
    }

    fun withAlpha(rgbColor: Int, alphaFraction: Float): Int {
        val alpha = (alphaFraction.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (rgbColor and 0x00FFFFFF) or (alpha shl 24)
    }

    fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int {
        return ((alpha and 0xFF) shl 24) or
            ((red and 0xFF) shl 16) or
            ((green and 0xFF) shl 8) or
            (blue and 0xFF)
    }
}
