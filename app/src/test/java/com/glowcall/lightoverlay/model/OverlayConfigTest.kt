package com.glowcall.lightoverlay.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayConfigTest {

    @Test
    fun effectiveAlpha_fullTintCapsBelowOpaqueForCallVisibility() {
        val config = OverlayConfig(
            mode = OverlayMode.FULL_TINT,
            intensity = 1.0f
        )
        val alpha = config.effectiveAlpha()
        assertTrue("Full tint alpha ($alpha) should stay <= 0.60 so call stays visible", alpha <= 0.60f)
    }

    @Test
    fun effectiveAlpha_ringFrameReachesFullBrightnessAtMaxIntensity() {
        val config = OverlayConfig(
            mode = OverlayMode.RING_FRAME,
            intensity = 1.0f
        )
        assertEquals(1.0f, config.effectiveAlpha(), 0.001f)
    }

    @Test
    fun overlayMode_fromIdFallsBackToRingFrame() {
        assertEquals(OverlayMode.TOP_BAR, OverlayMode.fromId("top_bar"))
        assertEquals(OverlayMode.RING_FRAME, OverlayMode.fromId("unknown_mode"))
        assertEquals(OverlayMode.RING_FRAME, OverlayMode.fromId(null))
    }
}
