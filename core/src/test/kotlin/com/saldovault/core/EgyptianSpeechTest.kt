package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class EgyptianSpeechTest {
    private fun parse(text:String)=FinancialParser.parse(text,emptyList(),emptyList(),emptyList(),diaryHints=true)
    @Test fun bilingualTermsAtWordBoundaries() {
        assertEquals("عملت deposit في ال CIB وبعدين دفعت ب InstaPay", EgyptianSpeech.bilingual("عملت ديبوزيت في السي آي بي وبعدين دفعت بإنستا باي"))
        assertEquals("اشتريت ٣ حاجات ب٨٥.٥ جنيه",EgyptianSpeech.bilingual("اشتريت ٣ حاجات ب٨٥.٥ جنيه"))
        assertEquals("استوبر وديبوزيتات",EgyptianSpeech.bilingual("استوبر وديبوزيتات"))
        assertEquals("دفعت Uber بال credit card",EgyptianSpeech.bilingual("دفعت أوبر بالكريدت كارد"))
    }

    @Test fun preserveBothScriptsAndNeverSpliceTwoAmounts() {
        assertEquals("دفعت 70 cash",EgyptianSpeech.select("دفعت 70 cash","دفعت سبعين جنيه كاش"))
        assertEquals("عملت deposit في البنك",EgyptianSpeech.select("عملت ديبوست فلبنك","عملت deposit في البنك"))
        assertEquals("دفعت ميتين جنيه",EgyptianSpeech.select("بربربر","دفعت ميتين جنيه"))
        assertEquals("I paid for lunch",EgyptianSpeech.select("I paid for lunch","دفعت ستين جنيه كاش"))
        assertEquals("",EgyptianSpeech.select("",""))
    }

    @Test fun numberVariantsAndMixedCurrency() {
        for((input,cost) in mapOf("بربعمية" to 400,"بتمنميه" to 800,"بسبعميه" to 700,"بتمانمية" to 800,"بتلتمية وخمسين" to 350,"بميتين وخمسة وعشرين" to 225)) {
            val entry=parse("جبت lunch $input جنيه كاش").single()
            assertEquals(input,Money(cost*100L,Currency.EGP),entry.amount)
            assertEquals(EntryKind.EXPENSE,entry.kind)
            assertEquals(PaymentMethod.CASH,entry.method)
        }
        assertEquals(Money(1200,Currency.USD),parse("دفعت twelve dollars بالديبت كارد").single().amount)
    }

    @Test fun noInventedMoneyOrAutomaticDeposit() {
        assertTrue(parse("جبت كيلو رز").isEmpty())
        assertNull(parse("مش جبت lunch بخمسين جنيه").single().kind)
        val deposit=parse("عملت ديبوزيت بمية دولار").single()
        assertNull(deposit.kind)
        assertTrue("deposit_direction_review" in deposit.issues)
        assertEquals(EntryKind.INCOME,parse("قبضت الفين جنيه").single().kind)
    }

    @Test fun memoryBudgetSeparatesHeavyAndBundledModels() {
        assertTrue(VoiceDecodePolicy.canAttemptBilingual(6_000_000_000,2_000_000_000,false))
        assertFalse(VoiceDecodePolicy.canAttemptFull(6_000_000_000,2_000_000_000,false))
        assertFalse(VoiceDecodePolicy.canAttemptBilingual(6_000_000_000,1_000_000_000,false))
        assertFalse(VoiceDecodePolicy.canAttemptBilingual(6_000_000_000,3_000_000_000,true))
    }
}
