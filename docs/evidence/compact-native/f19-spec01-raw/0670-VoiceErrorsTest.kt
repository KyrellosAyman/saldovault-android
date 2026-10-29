package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test

class VoiceErrorsTest {
    @Test fun nonSpeechGuidancePreservesRealOrMixedTranscriptsVerbatim() {
        val marker="[BLANK_AUDIO] [BLANK_AUDIO]"
        assertEquals("No speech recognized. Edit the transcript or record again.",voiceTranscriptPreview(marker,false,false))
        assertEquals("لم يتم التعرف على كلام. عدّل النص أو سجّل من جديد.",voiceTranscriptPreview(marker,false,true))
        assertEquals("No speech recognized. Edit the transcript or record again.",voiceTranscriptPreview("[BLANK_AUDIO] ".repeat(10000),false,false))
        for(text in listOf("دفعت 25 euro for books","[BLANK_AUDIO] paid 25 EGP","BLANK_AUDIO","[blank_audio]"))assertEquals(text,voiceTranscriptPreview(text,false,true))
        assertEquals("Waiting for transcript…",voiceTranscriptPreview("",true,false))
        assertEquals("Waiting for transcript…",voiceTranscriptPreview(marker,true,false))
        assertEquals("لا يوجد نص متاح.",voiceTranscriptPreview(" ",false,true))
    }
    @Test fun storedErrorsFollowLanguageChangesWithoutChangingTheirSource() {
        val original="Capture was interrupted. Saved audio can be resumed."
        val arabic=voiceFailureMessage(original,true)
        assertTrue(arabic.any { it in '\u0600'..'\u06ff' })
        assertEquals(original,voiceFailureMessage(arabic,false))
        assertEquals("Speech processing stopped. Saved audio is retained; try Resume saved audio.",voiceFailureMessage("توقفت معالجة الصوت. الصوت المحفوظ متاح؛ حاول استكماله.",false))
        assertEquals("",voiceFailureMessage("",true))
    }
    @Test fun technicalDiagnosticsStayOutOfUserFeedbackAndStorageHasUsefulGuidance() {
        for(arabic in listOf(false,true)) {
            val diagnostic="SyntheticException: /private/synthetic/audio.pcm.aes"
            val message=voiceFailureMessage(diagnostic,arabic)
            assertFalse(message.contains("SyntheticException"));assertFalse(message.contains("/private"))
            val storage=voiceFailureMessage("open failed: ENOSPC /private/synthetic/audio.pcm.aes",arabic)
            assertFalse(storage.contains("/private"));assertTrue(storage.contains(if(arabic)"مساحة"else"space"))
        }
    }
}
