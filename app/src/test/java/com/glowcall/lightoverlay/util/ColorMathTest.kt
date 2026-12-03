package com.glowcall.lightoverlay.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {

    @Test
    fun kelvinToRgb_warmHasMoreRedThanBlue() {
        val warm = ColorMath.kelvinToRgb(2700)
        val red = (warm ushr 16) and 0xFF
        val blue = warm and 0xFF
        assertTrue("Expected red ($red) > blue ($blue) for 2700K", red > blue)
        assertEquals(0xFF, (warm ushr 24) and 0xFF)
    }

    @Test
    fun kelvinToRgb_coolHasFullBlue() {
        val cool = ColorMath.kelvinToRgb(8000)
        val blue = cool and 0xFF
        val red = (cool ushr 16) and 0xFF
        assertEquals(255, blue)
        assertTrue("Expected blue ($blue) > red ($red) for 8000K", blue > red)
    }

    @Test
    fun hsvToRgb_primaryColorsMatchExpected() {
        assertEquals(0xFFFF0000.toInt(), ColorMath.hsvToRgb(0f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), ColorMath.hsvToRgb(120f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), ColorMath.hsvToRgb(240f, 1f, 1f))
    }

    @Test
    fun computeLightRgb_zeroTintMatchesKelvin() {
        val kelvinOnly = ColorMath.kelvinToRgb(4500)
        val computed = ColorMath.computeLightRgb(4500, hueDegrees = 180f, tintStrength = 0f)
        assertEquals(kelvinOnly, computed)
    }

    @Test
    fun withAlpha_preservesRgbAndScalesAlpha() {
        val color = ColorMath.withAlpha(0xFF112233.toInt(), 0.5f)
        assertEquals(0x112233, color and 0x00FFFFFF)
        val alpha = (color ushr 24) and 0xFF
        assertTrue("Expected ~128 alpha, got $alpha", alpha in 127..128)
    }
}
