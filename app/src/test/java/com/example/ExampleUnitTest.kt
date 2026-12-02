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

    @Test
    fun splitSpeechChunks_preservesLongTextWithoutDroppingWords() {
        val sentence = "আসসালামু আলাইকুম বস, এটি একটি দীর্ঘ ডকুমেন্ট বা উত্তরের অংশ যা সম্পূর্ণ পড়ে শোনানো প্রয়োজন।"
        val longText = (1..18).joinToString(" ") { "অংশ $it: $sentence" }
        assertTrue(longText.length > 1500)

        val chunks = VoicePipeline.splitSpeechChunks(longText, maxChunkChars = 420)
        assertTrue(chunks.size >= 4)
        chunks.forEach { chunk ->
            assertTrue("Chunk length ${chunk.length} exceeded 420", chunk.length <= 420)
        }
        val joined = chunks.joinToString(" ")
        assertTrue(joined.contains("অংশ 1:"))
        assertTrue(joined.contains("অংশ 18:"))
    }

    @Test
    fun phoneticNameMatching_matchesBengaliAndEnglishContactVariants() {
        val store = com.example.service.NotificationReplyStore
        assertTrue(store.phoneticNameMatches("Anu", "অনু"))
        assertTrue(store.phoneticNameMatches("Anu Akter", "অনুকে"))
        assertTrue(store.phoneticNameMatches("Rahim", "রহিম ভাই"))
        assertTrue(store.phoneticNameMatches("Karim", "করিম"))
        assertTrue(store.phoneticNameMatches("Shafiq", "শফিক"))
        assertFalse(store.phoneticNameMatches("Rahim", "অনু"))
    }

    @Test
    fun notificationClassifier_detectsIncomingOutgoingCallsAndSms() {
        val smsIn = com.example.service.NotificationClassifier.classifyRaw(
            pkg = "com.google.android.apps.messaging",
            category = "msg",
            channelId = "incoming",
            title = "Anu",
            body = "বাসায় ফিরে এসো"
        )
        assertEquals(com.example.data.local.EventType.SMS, smsIn?.eventType)
        assertEquals(com.example.service.NotificationDirection.INCOMING, smsIn?.direction)

        val callOut = com.example.service.NotificationClassifier.classifyRaw(
            pkg = "com.google.android.dialer",
            category = "call",
            channelId = "outgoing",
            title = "Rahim",
            body = "Dialing...",
            isOngoing = true
        )
        assertEquals(com.example.data.local.EventType.CALL, callOut?.eventType)
        assertEquals(com.example.service.NotificationDirection.OUTGOING, callOut?.direction)
    }
}
