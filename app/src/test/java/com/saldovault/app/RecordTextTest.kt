package com.saldovault.app

import com.saldovault.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class RecordTextTest {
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
