package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class VoiceTextTest {
    private fun drafts(text: String) = DiaryCapture.parse(text, emptyList(), emptyList(), emptyList())

    @Test fun eventsCannotFakeCodeSwitching() {
        assertFalse(VoiceText.mixed("دفعت <hesitation> ٤٠ جنيه"))
        assertTrue(VoiceText.mixed("دفعت <hesitation> ٤٠ جنيه at Carrefour"))
        assertEquals("بعدين دفعت ٤٠ جنيه", VoiceText.clean("بعدين بعدين <hesitation>دفعت ٤٠ جنيه [BLANK_AUDIO]"))
        assertEquals("50 50 CIB", VoiceText.clean("50 50 CIB"))
    }
    @Test fun egyptianPricesAndSpokenTransitionsStaySeparate() {
        val text = "اشتريت لبن بعشرين جنيه وبعدين سحبت من البنك ميتين جنيه وبعدها جبت هدية بتلتمية وخمسين جنيه"
        val rows = drafts(text)
        assertEquals(listOf(2000L,20000L,35000L), rows.map { it.payment.amount?.minor })
        assertEquals(listOf("اشتريت لبن بعشرين جنيه","وبعدين سحبت من البنك ميتين جنيه","وبعدها جبت هدية بتلتمية وخمسين جنيه"),
            VoiceText.excerpts(text,rows))
    }
    @Test fun ambiguousAmountsNeverRepeatAnEntireNote() {
        val text = "I paid 18 EGP coffee 45 EGP bread"
        val rows = drafts(text)
        assertEquals(listOf("18 EGP","45 EGP"), VoiceText.excerpts(text,rows))
    }
    @Test fun mixedNoteKeepsOriginalNamesInTheirOwnExcerpt() {
        val text = "دفعت 20 جنيه في Uber وبعدين عملت deposit 50 EUR في البنك"
        val rows = drafts(text)
        assertEquals(listOf("دفعت 20 جنيه في Uber","وبعدين عملت deposit 50 EUR في البنك"),VoiceText.excerpts(text,rows))
    }
}
