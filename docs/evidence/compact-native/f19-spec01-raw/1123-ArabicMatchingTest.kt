package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class ArabicMatchingTest {
    private val food=Category("food","Dining","مطاعم","🍽","#D9B76A",listOf("مطعم","قهوة"))
    @Test fun attachedArabicArticlesAndPrepositionsDoNotNeedManualAliases() {
        for(word in listOf("القهوة","بالقهوة","والقهوة","وبالقهوة","للقهوة","وللقهوة"))assertEquals(word,"food",CategoryResolver.resolve("دفعت ٥٠ جنيه مقابل $word",listOf(food)).categoryId)
        assertEquals("food",CategoryResolver.resolve("دفعت ٢٠٠ جنيه بالمطعم",listOf(food)).categoryId)
    }
    @Test fun wholeWordBoundariesAndAmbiguityArePreserved() {
        assertNull(CategoryResolver.resolve("قهوته",listOf(food)).categoryId)
        assertNull(CategoryResolver.resolve("القهوة",listOf(food,food.copy(id="other",english="Cafe",arabic="مقهى"))).categoryId)
        assertFalse(CategoryResolver.containsPhrase("supermarket","market"))
    }
    @Test fun spokenAccountNamesResolveWithoutASeparateAliasSetup() {
        val accounts=listOf(Account("bank","Euro bank",Currency.EUR,AccountType.ASSET),Account("other","Other euro",Currency.EUR,AccountType.ASSET))
        val instruments=accounts.map { Instrument(it.id,PaymentMethod.DEBIT,aliases=listOf(it.name)) }
        val c=FinancialParser.parse("I paid 25 EUR from Euro bank for قهوة",accounts,instruments,listOf(food)).single()
        assertEquals("bank",c.accountId);assertEquals(2500L,c.amount?.minor);assertEquals("food",c.categoryId)
    }
    @Test fun amountAndNumberWordNormalizationIsNotStemmed() {
        assertEquals("الف",CategoryResolver.normalize("ألف"))
        assertEquals(1000.toBigDecimal(),NumberWords.find("ألف جنيه").single().value)
    }
}
