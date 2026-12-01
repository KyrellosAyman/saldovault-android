package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TransactionCsvTest {
    private val today=LocalDate.of(2026,10,21)
    private val bank=Account("bank","Euro bank",Currency.EUR,AccountType.ASSET)
    private val cats=listOf(Category("food","Food","طعام","🍽","#D9B76A",emptyList()))
    private fun parse(rows:String,accounts:List<Account> = listOf(bank))=TransactionCsv.parse(TransactionCsv.template()+rows,accounts,cats,today)
    @Test fun quotedMultilingualNotesAndDecimalAmountsStayExact() {
        val p=parse("2026-10-20,EXPENSE,\"1,250.50\",EUR,Euro bank,طعام,\"قهوة, coffee\nwith \"\"friends\"\"\"\r\n")
        assertTrue(p.issues.isEmpty());val r=p.transactions.single();assertEquals(125050L,r.amount.minor);assertEquals("قهوة, coffee\nwith \"friends\"",r.note)
    }
    @Test fun currencyMismatchAmbiguousAccountAndFutureDateStayOut() {
        assertEquals(1,parse("2026-10-20,EXPENSE,25,EGP,Euro bank,Food,x").issues.size)
        assertEquals(1,parse("2026-10-20,EXPENSE,25,EUR,Euro bank,Food,x",listOf(bank,bank.copy(id="other"))).issues.size)
        assertEquals(1,parse("2026-10-22,EXPENSE,25,EUR,Euro bank,Food,x").issues.size)
    }
    @Test fun importIdentityStableForReopeningSameFile() {
        val row="2026-10-20,REFUND,25,EUR,bank,food,Refund"
        assertEquals(parse(row).transactions.single().key,parse(row).transactions.single().key)
        assertEquals(EntryKind.REFUND,parse(row).transactions.single().kind)
    }
    @Test fun malformedQuotesHeaderAndNegativeAmountAreRejected() {
        for(row in listOf("2026-10-20,EXPENSE,25,EUR,bank,food,\"open","2026-10-20,EXPENSE,25,EUR,bank,food,\"x\"bad"))assertTrue(runCatching { parse(row) }.isFailure)
        assertTrue(runCatching { TransactionCsv.parse("amount,type\n25,EXPENSE",listOf(bank),cats,today) }.isFailure)
        assertEquals(1,parse("2026-10-20,EXPENSE,-25,EUR,bank,food,x").issues.size)
    }
    @Test fun incomeDoesNotNeedExpenseCategoryAndBadRowsRemainVisible() {
        val p=parse("2026-10-20,INCOME,2000,EUR,bank,,Salary\n2026-10-20,EXPENSE,25,EUR,bank,Missing,x")
        assertEquals(1,p.transactions.size);assertEquals(3,p.issues.single().row);assertNull(p.transactions.single().categoryId)
    }

    @Test fun previewRejectsManagedFundingAndFlagsArchivedExpenseButAllowsRefund() {
        val managed=bank.copy(id="managed:wealth:example")
        val legacy=cats.single().copy(archivedAt=1)
        val text=TransactionCsv.template()+"2026-10-20,EXPENSE,25,EUR,bank,Food,New expense\n"+
            "2026-10-20,REFUND,10,EUR,bank,Food,Historical refund\n"+
            "2026-10-20,EXPENSE,25,EUR,${managed.id},Food,Managed\n"
        val parsed=TransactionCsv.parse(text,listOf(bank,managed),listOf(legacy),today)
        assertEquals(listOf(EntryKind.REFUND),parsed.transactions.map { it.kind })
        assertEquals(listOf("Choose an active category","Account must match one active account in this currency"),parsed.issues.map { it.message })
    }

    @Test fun batchMatchingKeepsExactKindMoneyAndTimeRules() {
        val at=java.time.Instant.parse("2026-10-20T12:00:00Z")
        val expense=Account("food:EUR","Food",Currency.EUR,AccountType.EXPENSE)
        val credit=Account("cash","Cash",Currency.EUR,AccountType.ASSET)
        val entries=listOf(
            Ledger.payment("x","x",bank,expense,Money(2500,Currency.EUR),EntryKind.REFUND,"refund",at.minusSeconds(86400)),
            Ledger.transfer("y","y",bank,credit,Money(2500,Currency.EUR),Money(2500,Currency.EUR),at.plusSeconds(10),"move"),
        )
        val index=RecordMatcher.BatchIndex(entries,setOf(bank.id,credit.id))
        for(account in listOf(bank,credit))for(kind in listOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))
            for(whenPaid in listOf(at.minusNanos(1),at,at.plusNanos(1))) {
                val amount=Money(2500,Currency.EUR)
                assertEquals(RecordMatcher.possible(entries,account.id,amount,kind,whenPaid).isNotEmpty(),
                    index.contains(account.id,amount,kind,whenPaid))
            }
        val additional=Ledger.payment("z","z",bank,expense,Money(900,Currency.EUR),EntryKind.EXPENSE,"new",at)
        index.add(additional)
        assertTrue(index.contains(bank.id,Money(900,Currency.EUR),EntryKind.EXPENSE,at))
        assertFalse(index.contains(bank.id,Money(900,Currency.USD),EntryKind.EXPENSE,at))
    }
}
