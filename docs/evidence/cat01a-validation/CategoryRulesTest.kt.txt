package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class CategoryRulesTest {
    private fun c(id:String,parent:String?=null)=Category(id,id,"فئة $id","lucide:wallet","#D9B76A",emptyList(),parent)
    @Test fun parentsMustExistAndCannotCycle() {
        val a=c("a");val b=c("b","a")
        CategoryRules.validateAll(listOf(a,b))
        assertTrue(runCatching { CategoryRules.validate(a.copy(parentId="b"),listOf(a,b)) }.isFailure)
        assertTrue(runCatching { CategoryRules.validate(c("c","missing"),listOf(a,b)) }.isFailure)
    }
    @Test fun normalizedArabicNamesCannotCollideOnCreateOrRename() {
        val a=c("a").copy(arabic="إدّخار")
        assertTrue(runCatching { CategoryRules.validate(c("b").copy(arabic="ادخار"),listOf(a)) }.isFailure)
        CategoryRules.validate(a.copy(english="Savings"),listOf(a))
    }
    @Test fun renameAndAssetSelectionKeepStableIdentity() {
        val a=c("a");val b=c("b","a")
        CategoryRules.validate(a.copy(english="New name",icon="asset:"+"1".repeat(64)),listOf(a,b))
        assertEquals("a",b.parentId)
    }
    @Test fun backupRejectsInvalidNamesColorsAndDuplicateIds() {
        for(a in listOf(c("a").copy(english=""),c("a").copy(accent="#xx0000"),c("a").copy(notes="x".repeat(1001))))assertTrue(runCatching { CategoryRules.validateAll(listOf(a)) }.isFailure)
        assertTrue(runCatching { CategoryRules.validateAll(listOf(c("a"),c("a"))) }.isFailure)
    }
    @Test fun editableCategoryFieldsHaveActionableValidation() {
        val a=c("a")
        for((category,message) in listOf(
            a.copy(english="") to "Enter an English name of 1 to 60 characters.",
            a.copy(english="x".repeat(61)) to "Enter an English name of 1 to 60 characters.",
            a.copy(arabic="") to "Enter an Arabic name of 1 to 60 characters.",
            a.copy(arabic="س".repeat(61)) to "Enter an Arabic name of 1 to 60 characters.",
            a.copy(accent="invalid") to "Enter a colour as #RRGGBB, for example #D9B76A."
        ))assertEquals(message,runCatching { CategoryRules.validate(category,emptyList()) }.exceptionOrNull()?.message)
    }

}
