package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class CategoryVocabularyTest {
    private val categories=listOf(
        Category("food","Food","طعام","🍽","#12AB34",listOf("dinner","coffee","عشاء","قهوة")),
        Category("groceries","Groceries","بقالة","🛒","#12AB34",listOf("supermarket","carrefour","سوبر ماركت","كارفور")),
        Category("transport","Transport","مواصلات","🚗","#12AB34",listOf("uber","اوبر","taxi","تاكسي")),
        Category("subscriptions","Subscriptions","اشتراكات","↻","#12AB34",listOf("netflix"))
    )
    @Test fun explicitMeaningOverridesGenericMerchantsInBothLanguages() {
        for(text in listOf("Food at Carrefour","dinner at Carrefour","قهوة من كارفور","Transport at Carrefour","المواصلات من كارفور")) {
            assertEquals(text,if(text.startsWith("Transport")||text.startsWith("المواصلات"))"transport"else"food",CategoryResolver.resolve(text,categories).categoryId)
        }
        for((text,id)in listOf("Carrefour" to "groceries","كارفور" to "groceries","Uber" to "transport","اوبر" to "transport","Netflix" to "subscriptions","dinner coffee" to "food"))assertEquals(id,CategoryResolver.resolve(text,categories).categoryId)
    }
    @Test fun competingMeaningsStayReviewableRegardlessOfPhraseLength() {
        for(text in listOf("Transport at supermarket","المواصلات في سوبر ماركت","Groceries and dinner","Uber Carrefour")) {
            val match=CategoryResolver.resolve(text,categories)
            assertNull(text,match.categoryId);assertEquals(2,match.alternatives.size)
        }
        val account=Account("cash","Cash",Currency.EGP,AccountType.ASSET)
        val parsed=FinancialParser.parse("I paid 20 EGP cash for groceries and dinner",listOf(account),listOf(Instrument("cash",PaymentMethod.CASH)),categories).single()
        assertTrue("category_unknown" in parsed.issues);assertFalse(parsed.canAutoPost(true,true,false))
    }
    @Test fun learnedCorrectionIsExactActiveAndDoesNotChangeOriginalCategories() {
        val phrase="I paid 20 EGP cash at shared shop"
        val learned=mapOf(CategoryResolver.normalize(phrase) to "food")
        assertEquals("food",CategoryResolver.resolve(phrase,categories,learned).categoryId)
        assertNull(CategoryResolver.resolve("I paid 30 EGP cash at shared shop",categories,learned).categoryId)
        assertNull(CategoryResolver.resolve(phrase,categories.map { if(it.id=="food")it.copy(archivedAt=1)else it },learned).categoryId)
        for(merchant in listOf("Carrefour","كارفور")) {
            val correction=mapOf(CategoryResolver.normalize(merchant) to "food")
            assertEquals("food",CategoryResolver.resolve(merchant,categories,correction).categoryId)
            assertNull(CategoryResolver.resolve(merchant,categories,mapOf(CategoryResolver.normalize(merchant) to "missing-category")).categoryId)
            assertNull("Archived correction must not silently fall back to a generic merchant",CategoryResolver.resolve(merchant,categories.map { if(it.id=="food")it.copy(archivedAt=1)else it },correction).categoryId)
        }
        assertEquals(listOf("dinner","coffee","عشاء","قهوة"),categories.first().aliases)
    }
}
