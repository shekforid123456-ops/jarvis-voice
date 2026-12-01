package com.example

import com.example.actions.DeviceActionType
import com.example.voice.VoicePipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun voiceGenderDetection_distinguishesMaleAndFemaleVoices() {
        assertFalse(VoicePipeline.isFemaleVoice("Orus"))
        assertFalse(VoicePipeline.isFemaleVoice("Charon"))
        assertTrue(VoicePipeline.isFemaleVoice("Aoede"))
        assertTrue(VoicePipeline.isFemaleVoice("Kore"))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.SEARCH_IN_APP))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.SEARCH_GALLERY_PHOTOS))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.REPLY_TO_NOTIFICATION))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.SEND_MESSENGER_MESSAGE))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.SEND_IMO_MESSAGE))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.VOLUME_UP))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.VOLUME_DOWN))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.MUTE_MEDIA))
        assertTrue(DeviceActionType.entries.contains(DeviceActionType.OPEN_CAMERA))
        assertEquals(1.0f, com.example.data.preferences.JarvisPreferences().speechSpeed)
    }

    @Test
    fun softSpeechAutoGain_boostsWhisperWithoutClippingLoudSpeech() {
        fun sampleToBytes(samples: ShortArray): ByteArray {
            val out = ByteArray(samples.size * 2)
            for (i in samples.indices) {
                val s = samples[i].toInt()
                out[i * 2] = (s and 0xFF).toByte()
                out[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
            }
            return out
        }

        fun peakOf(bytes: ByteArray): Int {
            var maxAbs = 0
            for (i in 0 until bytes.size / 2) {
                val lo = bytes[i * 2].toInt() and 0xFF
                val hi = bytes[i * 2 + 1].toInt()
                val s = ((hi shl 8) or lo).toShort().toInt()
                maxAbs = maxOf(maxAbs, kotlin.math.abs(s))
            }
            return maxAbs
        }

        // Whisper/soft speech (peak = 1600) should boost strongly up toward ~21000 without clipping
        val quietPcm = sampleToBytes(shortArrayOf(0, 600, -1200, 1600, -900, 400))
        val boostedQuiet = VoicePipeline.normalizePcmForSoftSpeech(quietPcm)
        val quietPeak = peakOf(boostedQuiet)
        assertTrue("Expected boosted quiet speech peak near 21000, got $quietPeak", quietPeak in 19000..22500)

        // Normal/loud speech (peak = 24000) should pass through unchanged
        val loudPcm = sampleToBytes(shortArrayOf(0, 12000, -24000, 18000))
        val passedLoud = VoicePipeline.normalizePcmForSoftSpeech(loudPcm)
        assertEquals(24000, peakOf(passedLoud))
    }
}
