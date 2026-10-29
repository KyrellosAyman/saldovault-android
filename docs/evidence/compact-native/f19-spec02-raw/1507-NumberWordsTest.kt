package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class NumberWordsTest {
    private fun amount(s:String)=NumberWords.find(s).single().value.stripTrailingZeros()
    @Test fun egyptianConjunctions(){assertEquals(BigDecimal("152"),amount("مية واتنين وخمسين"))}
    @Test fun englishThousandsAndHundreds(){assertEquals(BigDecimal("2345"),amount("two thousand three hundred and forty-five"))}
    @Test fun arabicThousands(){assertEquals(BigDecimal("1250").stripTrailingZeros(),amount("الف ومتين وخمسين"))}
    @Test fun halvesAndDecimals(){assertEquals(BigDecimal("50.5"),amount("خمسين ونص"));assertEquals(BigDecimal("12.25"),amount("twelve point two five"))}
    @Test fun noNumberForOrdinaryWords(){assertTrue(NumberWords.find("ذهبت للمطعم ثم البيت").isEmpty())}
    @Test fun retainsExactOriginalEvidenceSpan(){val text="I paid twenty-five pounds";val n=NumberWords.find(text).single();assertEquals("twenty-five",text.substring(n.start,n.end))}
    @Test fun codeSwitchedWordAmountMapsToNativeBank(){
        val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET);val food=Category("food","Food","طعام","x","#D9B76A",listOf("coffee"))
        val parsed=FinancialParser.parse("دفعت مية وخمسين جنيه for coffee with debit card ending 4821",listOf(bank),listOf(Instrument(bank.id,PaymentMethod.DEBIT,"4821")),listOf(food)).single()
        assertEquals(15000L,parsed.amount!!.minor);assertEquals("bank",parsed.accountId);assertEquals("food",parsed.categoryId);assertTrue(parsed.issues.toString(),parsed.issues.isEmpty())
    }
    @Test fun wordsNearTwoPurchasesRemainSeparate(){assertEquals(listOf(BigDecimal("50"),BigDecimal("20")),NumberWords.find("fifty for coffee and twenty for taxi").map { it.value })}
}
