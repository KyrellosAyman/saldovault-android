package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpeechBoundaryTest {
    @Test fun bundledVadInitializesThroughAndroidJniAndValidatesFrames() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val model=BoundaryModel.ensure(context);assertEquals(885098L,model.length())
        val handle=WhisperNative.vadOpen(model.absolutePath);assertTrue(handle!=0L)
        try {
            repeat(3){val p=WhisperNative.speechProbability(handle,FloatArray(512));assertTrue(p.isFinite()&&p in 0f..1f)}
            assertEquals(-1f,WhisperNative.speechProbability(handle,FloatArray(511)))
            assertEquals(-1f,WhisperNative.speechProbability(0L,FloatArray(512)))
        }finally { WhisperNative.vadClose(handle) }
    }
}
