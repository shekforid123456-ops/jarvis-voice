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
    }
}
