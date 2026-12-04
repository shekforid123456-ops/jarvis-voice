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
        assertTrue(store.phoneticNameMatches("Shekhforid A", "শেখ ফরিদ এ"))
        assertTrue(store.phoneticNameMatches("Shekhforid A", "শেখ ফরিদকে"))
        assertTrue(store.phoneticNameMatches("ripa appu", "রিপা আপু"))
        assertTrue(store.phoneticNameMatches("Easin Raj", "ইয়াসিন রাজ"))
        assertTrue(store.phoneticNameMatches("Halim", "হালিমকে"))
        assertTrue(store.phoneticNameMatches("Sima Amar Bon", "সীমা আমার বোন"))
        assertTrue(store.phoneticNameMatches("জামাই", "জামাইয়ের"))
        assertFalse(store.phoneticNameMatches("Rahim", "অনু"))

        val translit = store.transliterateToCleanEnglishName("শেখ ফরিদ এ-কে")
        assertTrue("Expected English transliteration, got $translit", translit.contains("Shekh", ignoreCase = true) || translit.contains("Sheikh", ignoreCase = true))
    }

    @Test
    fun whatsappNumberSanitizer_normalizesBangladeshNumbersAndRejectsShortCodes() {
        assertEquals("8801708004627", com.example.actions.DeviceActionExecutor.sanitizeWhatsAppNumber("01708004627"))
        assertEquals("8801708004627", com.example.actions.DeviceActionExecutor.sanitizeWhatsAppNumber("০১৭০৮০০৪৬২৭"))
        assertEquals("8801614603753", com.example.actions.DeviceActionExecutor.sanitizeWhatsAppNumber("+880 1614-603753"))
        assertEquals(null, com.example.actions.DeviceActionExecutor.sanitizeWhatsAppNumber("6666"))
        assertEquals(null, com.example.actions.DeviceActionExecutor.sanitizeWhatsAppNumber("123"))
    }

    @Test
    fun convertSpokenNumbersToDigits_convertsSpelledPhoneAndScaledNumbersWhileKeepingProse() {
        val phoneSample = "বস, আপনার কন্টাক্ট লিস্টে জামাইয়ের নম্বরটি অর্থাৎ শূন্য এক সাত শূন্য আট শূন্য শূন্য চার ছয় দুই সাত সেভ করে নিন।"
        val convertedPhone = com.example.ai.JarvisAiService.convertSpokenNumbersToDigits(phoneSample)
        assertTrue("Expected 01708004627 in: $convertedPhone", convertedPhone.contains("01708004627"))

        val doubleZero = com.example.ai.JarvisAiService.convertSpokenNumbersToDigits("কোড হলো ডাবল শূন্য সাত আট।")
        assertTrue("Expected 0078 in: $doubleZero", doubleZero.contains("0078"))

        val scaled = com.example.ai.JarvisAiService.convertSpokenNumbersToDigits("মোট এক লক্ষ বুদ্ধিমত্তা ও পাঁচশো টাকা, সাথে বত্রিশ শতাংশ ছাড়।")
        assertTrue("Expected 100000 in: $scaled", scaled.contains("100000"))
        assertTrue("Expected 500 in: $scaled", scaled.contains("500"))
        assertTrue("Expected 32% in: $scaled", scaled.contains("32%"))

        val prose = "একটি বই এবং একজন বন্ধু নিয়ে একসাথে চলো।"
        assertEquals(prose, com.example.ai.JarvisAiService.convertSpokenNumbersToDigits(prose))
    }

    @Test
    fun notificationClassifier_allowsOnlyPhoneCallsAndWhatsAppMessengerImoLive() {
        val callIn = com.example.service.NotificationClassifier.classifyRaw(
            pkg = "com.google.android.dialer",
            category = "call",
            channelId = "incoming",
            title = "Shekhforid A",
            body = "Incoming call",
            hasIncomingCallActions = true
        )
        assertEquals(com.example.data.local.EventType.CALL, callIn?.eventType)
        assertTrue(
            com.example.service.NotificationClassifier.isAllowedLiveNotification(
                pkg = "com.google.android.dialer",
                appLabel = "Phone",
                eventType = com.example.data.local.EventType.CALL
            )
        )

        assertTrue(com.example.service.NotificationClassifier.isTrackedSocialMessagingPackage("com.whatsapp", "WhatsApp"))
        assertTrue(com.example.service.NotificationClassifier.isTrackedSocialMessagingPackage("com.facebook.orca", "Messenger"))
        assertTrue(com.example.service.NotificationClassifier.isTrackedSocialMessagingPackage("com.imo.android.imoim", "imo"))
        assertFalse(com.example.service.NotificationClassifier.isTrackedSocialMessagingPackage("org.telegram.messenger", "Telegram"))

        assertFalse(
            com.example.service.NotificationClassifier.isAllowedLiveNotification(
                pkg = "com.google.android.apps.messaging",
                appLabel = "Messages",
                eventType = com.example.data.local.EventType.SMS,
                isSelfTest = false
            )
        )
        assertFalse(
            com.example.service.NotificationClassifier.isAllowedLiveNotification(
                pkg = "org.telegram.messenger",
                appLabel = "Telegram",
                eventType = com.example.data.local.EventType.MESSAGE,
                isSelfTest = false
            )
        )
        assertTrue(
            com.example.service.NotificationClassifier.isAllowedLiveNotification(
                pkg = "com.whatsapp",
                appLabel = "WhatsApp",
                eventType = com.example.data.local.EventType.MESSAGE,
                isSelfTest = false
            )
        )
    }

    @Test
    fun femaleVoiceCodeMatching_andAudioCueSynthesis_workReliably() {
        assertTrue(VoicePipeline.matchesVoiceGenderCode("bn-bd-x-bnf#female_1-local", null, wantFemale = true))
        assertTrue(VoicePipeline.matchesVoiceGenderCode("bn-in-x-bna-local", null, wantFemale = true))
        assertTrue(VoicePipeline.matchesVoiceGenderCode("ben-bgd-f00", null, wantFemale = true))
        assertFalse(VoicePipeline.matchesVoiceGenderCode("bn-bd-x-bnm#male_1-local", null, wantFemale = true))
        assertTrue(VoicePipeline.matchesVoiceGenderCode("bn-bd-x-bnm#male_1-local", null, wantFemale = false))

        val listenStartCue = VoicePipeline.synthesizeTwoToneCuePcm(659.25, 987.77, noteSeconds = 0.055, amplitude = 0.28)
        val listenEndCue = VoicePipeline.synthesizeTwoToneCuePcm(830.61, 622.25, noteSeconds = 0.042, amplitude = 0.26)
        val speakStartCue = VoicePipeline.synthesizeTwoToneCuePcm(392.0, 523.25, noteSeconds = 0.055, amplitude = 0.26)
        val speakEndCue = VoicePipeline.synthesizeTwoToneCuePcm(523.25, 349.23, noteSeconds = 0.060, amplitude = 0.24)
        val allCues = listOf(listenStartCue, listenEndCue, speakStartCue, speakEndCue)
        allCues.forEach { assertTrue(it.isNotEmpty()) }
        for (i in allCues.indices) {
            for (j in i + 1 until allCues.size) {
                assertFalse("Cue $i and Cue $j must sound distinct", allCues[i].contentEquals(allCues[j]))
            }
        }

        val longArticle = (1..25).joinToString(" ") { "অনুচ্ছেদ $it: এটি একটি দীর্ঘ বিস্তারিত প্রতিবেদন।" }
        val neuralChunks = VoicePipeline.splitSpeechChunks(longArticle, maxChunkChars = 1050)
        assertTrue(neuralChunks.isNotEmpty())
        assertTrue(neuralChunks.joinToString(" ").contains("অনুচ্ছেদ 25:"))
    }

    @Test
    fun customAssistantNameAndUserTitle_resolvePreferencesAndWakeWordExtraction() {
        val defaultPrefs = com.example.data.preferences.JarvisPreferences()
        assertEquals("জার্ভিস", defaultPrefs.effectiveAssistantName(isBn = true))
        assertEquals("Jarvis", defaultPrefs.effectiveAssistantName(isBn = false))
        assertEquals("বস", defaultPrefs.effectiveUserTitle(isBn = true))
        assertEquals("Boss", defaultPrefs.effectiveUserTitle(isBn = false))
        assertFalse(defaultPrefs.hasCustomAssistantName())
        assertFalse(defaultPrefs.hasCustomUserTitle())

        val customPrefs = com.example.data.preferences.JarvisPreferences(
            assistantName = "অ্যালিসা",
            userTitle = "ফরিদ ভাই"
        )
        assertEquals("অ্যালিসা", customPrefs.effectiveAssistantName(isBn = true))
        assertEquals("ফরিদ ভাই", customPrefs.effectiveUserTitle(isBn = false))
        assertTrue(customPrefs.hasCustomAssistantName())
        assertTrue(customPrefs.hasCustomUserTitle())

        assertEquals(true to "আজকের আবহাওয়া বলো", VoicePipeline.extractAfterCustomWakeWord("অ্যালিসা আজকের আবহাওয়া বলো", "অ্যালিসা"))
        assertEquals(true to null, VoicePipeline.extractAfterCustomWakeWord("হ্যালো মিনা", "মিনা"))
        assertEquals(true to "what time is it", VoicePipeline.extractAfterCustomWakeWord("Hey Friday what time is it", "Friday"))
        assertEquals(false to null, VoicePipeline.extractAfterCustomWakeWord("রহিমকে ফোন দাও", "মিনা"))
        assertEquals(true to "ব্যাটারি কত", VoicePipeline.extractAfterCustomWakeWord("ও জার্ভিস ব্যাটারি কত", ""))
        assertEquals(true to null, VoicePipeline.extractAfterCustomWakeWord("যার বেস", ""))
        assertEquals(true to "সময় কত", VoicePipeline.extractAfterCustomWakeWord("যার বেস সময় কত", ""))
        assertEquals(true to "কী খবর", VoicePipeline.extractAfterCustomWakeWord("জার বেস কী খবর", ""))
        assertEquals(true to "হ্যালো", VoicePipeline.extractAfterCustomWakeWord("যার বেছ হ্যালো", ""))
    }

    @Test
    fun appUpdateChecker_normalizesEndpointsAndComparesVersions() {
        val checker = com.example.update.AppUpdateChecker

        val shortEndpoint = checker.normalizeUpdateEndpoint("farid/jarvis-voice")
        assertEquals(com.example.update.UpdateEndpointKind.GITHUB_RELEASES_ARRAY, shortEndpoint.kind)
        assertEquals("https://api.github.com/repos/farid/jarvis-voice/releases?per_page=6", shortEndpoint.fetchUrl)

        val webEndpoint = checker.normalizeUpdateEndpoint("https://github.com/farid/jarvis-voice/releases")
        assertEquals(com.example.update.UpdateEndpointKind.GITHUB_RELEASES_ARRAY, webEndpoint.kind)
        assertEquals("https://api.github.com/repos/farid/jarvis-voice/releases?per_page=6", webEndpoint.fetchUrl)

        val customEndpoint = checker.normalizeUpdateEndpoint("https://example.com/jarvis/update.json")
        assertEquals(com.example.update.UpdateEndpointKind.CUSTOM_JSON, customEndpoint.kind)

        assertTrue(checker.compareVersionNames("1.2.0", "1.0") > 0)
        assertEquals(0, checker.compareVersionNames("v1.0", "1.0.0"))
        assertTrue(checker.compareVersionNames("1.0", "2.0") < 0)

        val t1 = checker.parseIso8601UtcMillis("2026-12-03T11:00:00Z")
        val t2 = checker.parseIso8601UtcMillis("2026-12-03T12:00:00Z")
        assertTrue(t1 > 0L && t2 - t1 == 3_600_000L)
    }
}
