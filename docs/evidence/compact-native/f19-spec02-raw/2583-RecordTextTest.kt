package com.saldovault.app

import com.saldovault.core.*
import com.saldovault.app.data.AccountRow
import com.saldovault.app.data.VaultState
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class RecordTextTest {
    @Test fun auditSummaryKeepsNativeSignsCurrenciesAndArchivedAccountNames() {
        val state=VaultState(accounts=listOf(AccountRow("cash","Cash القاهرة","EGP","ASSET",true),AccountRow("card","Card","USD","LIABILITY"),AccountRow("equity:EGP","Equity","EGP","EQUITY"),AccountRow("clearing","Clearing","USD","CLEARING")))
        val row=JournalEntry("transfer","key",EntryKind.TRANSFER,Instant.EPOCH,"Original",listOf(Posting("cash",-1234,Currency.EGP),Posting("equity:EGP",1234,Currency.EGP),Posting("card",100,Currency.USD),Posting("clearing",-100,Currency.USD)))
        val original=row.copy()
        for(ar in listOf(false,true))assertEquals("\u2066-12.34 EGP\u2069 · Cash القاهرة\n\u2066+1 USD\u2069 · Card",auditPostingSummary(state,row,ar))
        assertEquals(original,row)
    }
    @Test fun auditSummaryRetainsInternalOnlyPostingContext() {
        val state=VaultState(accounts=listOf(AccountRow("fee","Fee","EGP","EXPENSE"),AccountRow("equity:EGP","Equity","EGP","EQUITY")))
        val row=JournalEntry("adjustment","key",EntryKind.ADJUSTMENT,Instant.EPOCH,"Original",listOf(Posting("fee",-250,Currency.EGP),Posting("equity:EGP",250,Currency.EGP)))
        assertEquals("\u2066-2.5 EGP\u2069 · Fee\n\u2066+2.5 EGP\u2069 · Opening equity",auditPostingSummary(state,row,false))
        assertEquals("\u2066-2.5 EGP\u2069 · Fee\n\u2066+2.5 EGP\u2069 · الأرصدة الافتتاحية",auditPostingSummary(state,row,true))
    }
    private fun entry(kind:EntryKind,note:String)=JournalEntry("record",if(kind==EntryKind.REVERSAL)"reverse:original"else"key",kind,Instant.EPOCH,note,emptyList(),reversesId=if(kind==EntryKind.REVERSAL)"original"else null)
    @Test fun onlyTypedGeneratedLabelsAreTranslated() {
        val opening=entry(EntryKind.OPENING,"Opening balance")
        assertEquals("الرصيد الافتتاحي",entryDisplayNote(opening,true));assertEquals(opening.note,entryDisplayNote(opening,false))
        val transfer=entry(EntryKind.TRANSFER,"Transfer · Cash القاهرة → Euro سوق")
        assertEquals("تحويل · \u2068Cash القاهرة → Euro سوق\u2069",entryDisplayNote(transfer,true))
        assertEquals(transfer.note,entryDisplayNote(transfer,false))
        val reversal=entry(EntryKind.REVERSAL,"Reversed: Wrong date تاريخ")
        assertEquals("عكس القيد: \u2068Wrong date تاريخ\u2069",entryDisplayNote(reversal,true))
        assertEquals(reversal.note,entryDisplayNote(reversal,false))
        assertEquals("Reversed: original note",entryDisplayNote(entry(EntryKind.EXPENSE,"Reversed: original note"),true))
        assertEquals("Opening balance",entryDisplayNote(entry(EntryKind.EXPENSE,"Opening balance"),true))
        for(note in listOf("Cafe القاهرة 123 / A-7","Transfer for lunch","Food & dining","Income"))
            for(ar in listOf(false,true))assertEquals(note,entryDisplayNote(entry(EntryKind.EXPENSE,note),ar))
        assertEquals("Opening balance",opening.note);assertEquals("Transfer · Cash القاهرة → Euro سوق",transfer.note)
    }
    @Test fun emptyNotesHaveReadableLabelsInsteadOfEnumNames() {
        for(kind in EntryKind.entries)for(ar in listOf(false,true)) {
            val text=entryDisplayNote(entry(kind,""),ar)
            assertTrue(text.isNotBlank());assertNotEquals(kind.name,text)
        }
    }
    @Test fun installmentAuditLabelsUseTheirStableWriterIdentities() {
        val matched=entry(EntryKind.REVERSAL,"Matched to actual installment · Home منزل").copy(idempotencyKey="reclassify:rule:payment")
        val corrected=entry(EntryKind.REVERSAL,"Payment correction: Wrong date تاريخ").copy(idempotencyKey="void-allocation:original")
        val restored=entry(EntryKind.EXPENSE,"Shop متجر · installment match undone").copy(idempotencyKey="restored-match:rule:payment")
        assertEquals("مطابقة بقسط مسدد · \u2068Home منزل\u2069",entryDisplayNote(matched,true))
        assertEquals("تصحيح السداد: \u2068Wrong date تاريخ\u2069",entryDisplayNote(corrected,true))
        assertEquals("\u2068Shop متجر\u2069 · أُلغيت مطابقة القسط",entryDisplayNote(restored,true))
        assertEquals("\u2068Shop متجر\u2069 · أُلغيت مطابقة القسط · أُلغيت مطابقة القسط",entryDisplayNote(restored.copy(note=restored.note+" · installment match undone"),true))
        for(row in listOf(matched,corrected,restored)) {
            assertEquals(row.note,entryDisplayNote(row,false))
            assertEquals(row.note,entryDisplayNote(row.copy(idempotencyKey="user-note"),true))
        }
    }
}
