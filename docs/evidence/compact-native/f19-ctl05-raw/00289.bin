package com.saldovault.core

import org.junit.Test
import org.junit.Assert.*
import java.time.Instant

class TagReportTest {
    @Test fun taggedCorrectionCancelsOriginalEvenWhenReplacementUsesDifferentTags() {
        val a=Account("bank","Bank",Currency.EGP,AccountType.ASSET);val c=Account("food:EGP","Food",Currency.EGP,AccountType.EXPENSE)
        val original=Ledger.payment("old","old",a,c,Money(1000,Currency.EGP),EntryKind.EXPENSE,"Old",Instant.EPOCH)
        val reversed=original.reversal("reverse",Instant.EPOCH)
        val corrected=Ledger.payment("new","new",a,c,Money(3000,Currency.EGP),EntryKind.EXPENSE,"New",Instant.EPOCH)
        val entries=listOf(original,reversed,corrected);val tags=mapOf("old" to listOf("Holiday"),"new" to listOf("Work"))
        fun total(tag:String)=FinancialReports.total(listOf(a,c),EntryTags.select(entries,{tags[it].orEmpty()},tag),emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor
        assertEquals(0L,total("holiday"));assertEquals(3000L,total("Work"));assertEquals(3000L,total(""))
    }
}
