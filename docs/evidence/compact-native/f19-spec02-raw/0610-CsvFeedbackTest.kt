package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test

class CsvFeedbackTest {
    @Test fun appOwnedValidationKeepsEnglishAndHasArabicGuidance() {
        val messages=listOf("CSV exceeds 8 MB","Expected seven columns","Future date needs a recurring plan","Type must be EXPENSE, INCOME or REFUND","Use an exact amount with at most two decimal places","Amount must be positive","Account must match one active account in this currency","Category must match one existing category","Note exceeds 2,000 characters","CSV exceeds 10,000 rows","Unexpected quote in CSV","Use LF or CRLF line endings","Unexpected text after a quoted field","Unclosed quoted CSV field","Fix every row error before importing","No transactions to import")
        for(raw in messages) {
            assertEquals(raw,csvImportFeedback(raw,false))
            val arabic=csvImportFeedback(raw,true);assertNotEquals(raw,arabic);assertTrue(arabic.any { it in '\u0600'..'\u06ff' })
        }
        assertEquals("يجب أن يكون المبلغ أكبر من الصفر.",csvImportFeedback("Amount must be positive",true))
        assertEquals("يجب أن يطابق الحساب حساباً نشطاً واحداً بهذه العملة.",csvImportFeedback("Account must match one active account in this currency",true))
    }
    @Test fun generatedParserDiagnosticsNeverEchoInputOrImplementationNames() {
        for(raw in listOf("No enum constant com.saldovault.core.EntryKind.PRIVATE_SYNTHETIC","No enum constant com.saldovault.core.Currency.PRIVATE_SYNTHETIC","Text 'PRIVATE_SYNTHETIC' could not be parsed at index 0","SyntheticSqlException /private/PRIVATE_SYNTHETIC","Overflow"))for(arabic in listOf(false,true)) {
            val text=csvImportFeedback(raw,arabic);assertFalse(text.contains("PRIVATE_SYNTHETIC"));assertFalse(text.contains("/private"));assertFalse(text.contains("com.saldovault"));assertNotEquals(raw,text)
            if(arabic)assertTrue(text.any { it in '\u0600'..'\u06ff' })
        }
        for(raw in listOf(null,""))assertTrue(csvImportFeedback(raw,true).isNotBlank())
    }
    @Test fun headerAndDuplicateGuidanceKeepOnlyTheRequiredFormatAndRow() {
        val header="Use columns: date, type, amount, currency, account, category, note"
        assertEquals(header,csvImportFeedback(header,false));assertTrue(csvImportFeedback(header,true).contains("date, type, amount, currency, account, category, note"))
        val duplicate="Row 23 resembles an existing payment. Review it before choosing separate payments."
        assertEquals(duplicate,csvImportFeedback(duplicate,false));assertEquals("الصف 23 يشبه معاملة مسجلة. راجعه قبل تأكيد أنها دفعة مستقلة.",csvImportFeedback(duplicate,true))
    }
    @Test fun importedCountIncludesZeroForAnIdempotentRepeat() {
        for(n in listOf(0,3,6,10000)) {
            assertEquals("Transactions imported: $n. Previously imported rows were skipped.",csvImportSuccess(n,false))
            assertEquals("المعاملات المستوردة: $n. تم تخطي الصفوف المستوردة سابقاً.",csvImportSuccess(n,true))
        }
    }
}
