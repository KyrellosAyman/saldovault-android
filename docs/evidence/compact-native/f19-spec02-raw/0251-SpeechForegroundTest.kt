package com.saldovault.app

import android.content.pm.ServiceInfo
import com.saldovault.app.speech.SpeechForeground
import org.junit.Test
import org.junit.Assert.*

class SpeechForegroundTest {
    @Test fun savedAudioUsesProcessingTypesWithoutMicrophoneAcrossAndroidVersions() {
        assertEquals(0,SpeechForeground.type(true,28))
        for(sdk in 29..34)assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,SpeechForeground.type(true,sdk))
        for(sdk in 35..36)assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING,SpeechForeground.type(true,sdk))
        assertEquals(0,SpeechForeground.type(false,29))
        for(sdk in 30..36)assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,SpeechForeground.type(false,sdk))
    }
}
