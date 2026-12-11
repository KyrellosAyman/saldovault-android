package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class SmsTemplateTest {
    private val text="Paid EGP 250 with debit card ending 4821 at Merchant"
    private val candidate=CaptureCandidate("fixture",text,Money(25000,Currency.EGP),EntryKind.EXPENSE,PaymentMethod.DEBIT,"bank",null,setOf("category_unknown"),0,text.length)
    private val template=SmsTemplate("MYBANK",SmsTemplate.shape(text),"bank",Currency.EGP,EntryKind.EXPENSE,"food")
    @Test fun approvedTemplateAcceptsNewAmountOnly(){val c=candidate.copy(text=text.replace("250","500"),amount=Money(50000,Currency.EGP));assertEquals("food",template.trusted(c,"MYBANK")?.categoryId)}
    @Test fun changedMerchantRequiresReview(){assertNull(template.trusted(candidate.copy(text=text.replace("Merchant","OtherMerchant")),"MYBANK"))}
    @Test fun differentSenderCannotReuseTemplate(){assertNull(template.trusted(candidate,"FAKEBANK"))}
    @Test fun otherCardCannotReuseTemplate(){assertNull(template.trusted(candidate.copy(accountId="other-card"),"MYBANK"))}
    @Test fun duplicateOrFutureIssuesRemainBlocked(){assertNull(template.trusted(candidate.copy(issues=setOf("possible_duplicate")),"MYBANK"));assertNull(template.trusted(candidate.copy(issues=setOf("negation_or_future_intent")),"MYBANK"))}
    @Test fun directionAndCurrencyCannotFlip(){assertNull(template.trusted(candidate.copy(kind=EntryKind.INCOME),"MYBANK"));assertNull(template.trusted(candidate.copy(amount=Money(25000,Currency.EUR)),"MYBANK"))}
    @Test fun arabicAndWesternDigitsShareShape(){assertEquals(SmsTemplate.shape("دفعت ٥٠٫٢٥ جنيه"),SmsTemplate.shape("دفعت 50.25 جنيه"))}
}
