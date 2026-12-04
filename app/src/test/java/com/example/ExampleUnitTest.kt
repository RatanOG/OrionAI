package com.example

import com.example.data.OrionModels
import com.example.data.OrionModes
import com.example.data.UserProfile
import com.example.data.VideoScene
import com.example.video.DeviceVideoCapabilities
import com.example.video.VideoEncoderMuxer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun orionModels_neverExposeThirdPartyBrandingInDisplayNames() {
        assertTrue(OrionModels.all.size >= 4)
        OrionModels.all.forEach { tier ->
            assertTrue(tier.displayName.startsWith("ORION"))
            assertFalse(tier.displayName.contains("Gemini", ignoreCase = true))
            assertFalse(tier.subtitle.contains("Gemini", ignoreCase = true))
        }
        assertEquals("orion_core", OrionModels.byId("unknown_id").id)
    }

    @Test
    fun orionModes_coverCoreIntelligenceCapabilities() {
        val ids = OrionModes.all.map { it.id }.toSet()
        assertTrue(ids.containsAll(listOf("CHAT", "DEEP_THINK", "REASONING", "FAST", "MATH", "CODE", "BUG_FIX", "TRANSLATE")))
        assertEquals("CHAT", OrionModes.byId("nonexistent").id)
    }

    @Test
    fun userProfile_defaultsMatchFirestoreSchema() {
        val profile = UserProfile()
        assertEquals("DARK", profile.themeMode)
        assertEquals("AUTO", profile.language)
        assertEquals("orion_core", profile.defaultModelId)
        assertEquals("", profile.videoBackendUrl)
        assertTrue(profile.memoryEnabled)
    }

    @Test
    fun videoEncoder_resolves720p1080pAndLowRamSafeDimensions() {
        assertEquals(1280 to 720, VideoEncoderMuxer.resolveDimensions("16:9", "720p", fastPreset = false, allow1080p = true, lowRamMode = false))
        assertEquals(1920 to 1088, VideoEncoderMuxer.resolveDimensions("16:9", "1080p", fastPreset = false, allow1080p = true, lowRamMode = false))
        // Clamps 1080p down to 720p on low-RAM or unsupported hardware
        assertEquals(1280 to 720, VideoEncoderMuxer.resolveDimensions("16:9", "1080p", fastPreset = false, allow1080p = false, lowRamMode = false))
        assertEquals(1280 to 720, VideoEncoderMuxer.resolveDimensions("16:9", "1080p", fastPreset = false, allow1080p = true, lowRamMode = true))
        // Multiples of 16 for universal Android 10 H.264 encoder compatibility
        val (w, h) = VideoEncoderMuxer.resolveDimensions("9:16", "480p", fastPreset = true)
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
    }

    @Test
    fun videoScene_effectiveDurationRespectsTrimBounds() {
        val trimmed = VideoScene(durationSeconds = 10L, trimStartSec = 2L, trimEndSec = 7L)
        assertEquals(5L, trimmed.effectiveDurationSeconds())

        val invalidBounds = VideoScene(durationSeconds = 6L, trimStartSec = 9L, trimEndSec = 10L)
        assertEquals(1L, invalidBounds.effectiveDurationSeconds())
    }

    @Test
    fun lowRamDecoder_computesPowerOfTwoInSampleSize() {
        assertEquals(4, DeviceVideoCapabilities.calculateInSampleSize(4000, 3000, 1000, 750))
        assertEquals(1, DeviceVideoCapabilities.calculateInSampleSize(800, 600, 1280, 720))
    }
}
