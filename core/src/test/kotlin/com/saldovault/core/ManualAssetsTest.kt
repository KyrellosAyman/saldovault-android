package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Fixed numerical oracles from the approved WEALTH-01 design; no generated clocks or identities. */
class ManualAssetsTest {
    private val at=Instant.parse("2026-10-20T10:00:00Z")
    private val assetId="10000000-0000-4000-8000-000000000001"
    private val header=ManualAssetHeader(assetId,"Gold holding",ManualAssetKind.GOLD,Currency.EUR,100000L,"2.5","oz")
    private val bank=Account("bank","Euro bank",Currency.EUR,AccountType.ASSET)
    private val income=Account("salary","Salary",Currency.EUR,AccountType.INCOME)
    private val expense=Account("food","Food",Currency.EUR,AccountType.EXPENSE)
    private val managedId="managed:wealth:$assetId"
    private val equityId="system:valuation:EUR"
    private fun request(n:Int,action:ManualAssetAction,expected:Int=n-1,time:Instant=at.plusSeconds(if(action is ManualAssetAction.Void)action.targetRevision.toLong()else n.toLong()),recorded:Instant=at.plusSeconds(n.toLong()))=ManualAssetRequest(
        eventId="20000000-0000-4000-8000-${n.toString().padStart(12,'0')}",
        journalId="30000000-0000-4000-8000-${n.toString().padStart(12,'0')}",
        operationKey="manual-asset:40000000-0000-4000-8000-${n.toString().padStart(12,'0')}",
        expectedRevision=expected,effectiveAt=time,recordedAt=recorded,action=action,evidenceId=null)
    private fun accounts(h:ManualAssetHeader=header)=listOf(bank,income,expense,ManualAssets.account(h),ManualAssets.equity(h.currency))
    private data class Book(val events:List<ManualAssetEvent> = emptyList(),val journals:List<JournalEntry> = emptyList())
    private fun append(b:Book,r:ManualAssetRequest,h:ManualAssetHeader=header,rows:List<Account> = accounts(h)):Pair<Book,ManualAssetChange> {
        val change=ManualAssets.prepare(h,b.events,r,rows,b.journals)
        return Book(b.events+change.event,b.journals+listOfNotNull(change.journal)) to change
    }
    private fun created(value:Long=100000,h:ManualAssetHeader=header)=append(Book(),request(1,ManualAssetAction.Create(value)),h).first
    private fun fails(block:()->Unit) { val failure=runCatching(block).exceptionOrNull();assertTrue("Expected a rejected invalid operation, got $failure",failure is IllegalArgumentException||failure is ArithmeticException) }
    private fun validate(b:Book,h:ManualAssetHeader=header,rows:List<Account> = accounts(h))=ManualAssets.validate(listOf(h),b.events,rows,b.journals)

    @Test fun deleteEstimateRebasesLaterSaleWithoutChangingProceeds() {
        val start=created()
        val estimated=append(start,request(2,ManualAssetAction.Estimate(120000))).first
        val sold=append(estimated,request(3,ManualAssetAction.Dispose(125000,bank.id))).first
        val revised=ManualAssets.withoutEvent(header,sold.events,2)
        val result=Book(revised.map { it.event },revised.mapNotNull { it.journal })
        validate(result)
        assertEquals(125000L,Ledger.balance(bank.id,result.journals))
        assertTrue(revised.last().state.disposed)
        assertEquals(100000L,revised.last().state.disposal!!.carryingMinor)
        val open=ManualAssets.withoutEvent(header,sold.events,3)
        assertEquals(120000L,open.last().state.valueMinor)
        assertFalse(open.last().state.disposed)
        assertTrue(ManualAssets.withoutEvent(header,sold.events,1).isEmpty())
    }

    @Test fun deletingReversedEstimateRemovesItsPairedVoid() {
        val estimated=append(created(),request(2,ManualAssetAction.Estimate(120000))).first
        val reversed=append(estimated,request(3,ManualAssetAction.Void(2,"Mistaken amount"))).first
        val final=append(reversed,request(4,ManualAssetAction.Estimate(150000))).first
        val revised=ManualAssets.withoutEvent(header,final.events,2)
        validate(Book(revised.map { it.event },revised.mapNotNull { it.journal }))
        assertEquals(2,revised.size)
        assertEquals(150000L,revised.last().state.valueMinor)
    }

    @Test fun recognitionAndEstimateUseExactEquityLegsWithoutIncomeOrExpense() {
        val recognition=runCatching { created() }
        assertTrue("Positive recognition must succeed: ${recognition.exceptionOrNull()}",recognition.isSuccess)
        val start=recognition.getOrThrow()
        assertEquals(listOf(Posting(managedId,100000,Currency.EUR),Posting(equityId,-100000,Currency.EUR)),start.journals.single().postings)
        val (book,change)=append(start,request(2,ManualAssetAction.Estimate(120000)))
        assertEquals(EntryKind.ADJUSTMENT,change.journal!!.kind)
        assertEquals(listOf(Posting(managedId,20000,Currency.EUR),Posting(equityId,-20000,Currency.EUR)),change.journal!!.postings)
        assertEquals(120000L,change.state.valueMinor)
        assertEquals(120000L,Ledger.balance(managedId,book.journals))
        for(type in listOf(AccountType.INCOME,AccountType.EXPENSE))assertEquals(0L,FinancialReports.total(accounts(),book.journals,emptyList(),type,Currency.EUR).amount.minor)
        validate(book)
    }

    @Test fun goldPurchaseAndSaleUseTotalPaidAndActualProceedsNotSpotPrice() {
        val h=header.copy(costBasisMinor=500_000L,units="10",unitLabel="g 21K")
        val initial=GoldPurchase.initialRecognitionMinor(h,630_000L)
        val start=created(initial,h)
        assertEquals(500_000L,Ledger.balance(managedId,start.journals))
        val (book,sale)=append(start,request(2,ManualAssetAction.Dispose(575_000L,bank.id)),h)
        val disposal=sale.state.disposal!!
        assertEquals(500_000L,disposal.costBasisMinor)
        assertEquals(575_000L,disposal.proceedsMinor)
        assertEquals(75_000L,disposal.gainMinor)
        assertEquals(575_000L,Ledger.balance(bank.id,book.journals))
        validate(book,h)
    }

    @Test fun disposalSeparatesProceedsCarryingValueAndKnownCostGain() {
        val estimated=append(created(),request(2,ManualAssetAction.Estimate(120000))).first
        val (book,change)=append(estimated,request(3,ManualAssetAction.Dispose(125000,bank.id)))
        assertEquals(EntryKind.TRANSFER,change.journal!!.kind)
        assertEquals(listOf(Posting(bank.id,125000,Currency.EUR),Posting(managedId,-120000,Currency.EUR),Posting(equityId,-5000,Currency.EUR)),change.journal!!.postings)
        assertEquals(0L,change.state.valueMinor);assertTrue(change.state.disposed)
        val disposal=change.state.disposal!!
        assertEquals(125000L,disposal.proceedsMinor);assertEquals(120000L,disposal.carryingMinor)
        assertEquals(100000L,disposal.costBasisMinor);assertEquals(25000L,disposal.gainMinor)
        for(type in listOf(AccountType.INCOME,AccountType.EXPENSE))assertEquals(0L,FinancialReports.total(accounts(),book.journals,emptyList(),type,Currency.EUR).amount.minor)
        assertEquals(125000L,Valuator.total(listOf(Money(Ledger.balance(managedId,book.journals),Currency.EUR),Money(Ledger.balance(bank.id,book.journals),Currency.EUR)),Currency.EUR,null).total.minor)
        validate(book)
    }

    @Test fun unknownBasisStaysUnknownAndUnitsNeverMultiplyTheWholeValue() {
        val unknown=header.copy(costBasisMinor=null)
        val start=created(h=unknown)
        assertEquals(100000L,Ledger.balance(managedId,start.journals))
        val (_,sale)=append(start,request(2,ManualAssetAction.Dispose(125000,bank.id)),unknown)
        assertNull(sale.state.disposal!!.costBasisMinor);assertNull(sale.state.disposal!!.gainMinor)
    }

    @Test fun zeroRecognitionUnchangedEstimateAndZeroZeroDisposalAreMetadataOnly() {
        val (start,c)=append(Book(),request(1,ManualAssetAction.Create(0)))
        assertNull(c.journal);assertNull(c.event.journalId)
        val (unchanged,e)=append(start,request(2,ManualAssetAction.Estimate(0)))
        assertNull(e.journal);assertNull(e.event.journalId);assertEquals(2,e.state.revision)
        val (disposed,d)=append(unchanged,request(3,ManualAssetAction.Dispose(0,bank.id)))
        assertNull(d.journal);assertNull(d.event.journalId);assertTrue(d.state.disposed)
        val (reopened,v)=append(disposed,request(4,ManualAssetAction.Void(3,"Incorrect disposal")))
        assertNull(v.journal);assertFalse(v.state.disposed);assertEquals(0L,v.state.valueMinor)
        validate(reopened)
    }

    @Test fun oneSidedDisposalsRemainBalancedAndOmitEveryZeroLeg() {
        val (_,free)=append(created(),request(2,ManualAssetAction.Dispose(0,bank.id)))
        assertEquals(listOf(Posting(managedId,-100000,Currency.EUR),Posting(equityId,100000,Currency.EUR)),free.journal!!.postings)
        val (_,found)=append(created(0),request(2,ManualAssetAction.Dispose(750,bank.id)))
        assertEquals(listOf(Posting(bank.id,750,Currency.EUR),Posting(equityId,-750,Currency.EUR)),found.journal!!.postings)
        for(j in listOf(free.journal!!,found.journal!!)){assertTrue(j.postings.none { it.signedMinor==0L });j.validate(accounts().associateBy { it.id })}
    }

    @Test fun longBoundaryValuationsAreExactAndCombinedWealthStillThrowsOnOverflow() {
        val start=created(Long.MAX_VALUE)
        val (zero,drop)=append(start,request(2,ManualAssetAction.Estimate(0)))
        assertEquals(-Long.MAX_VALUE,drop.journal!!.postings.first().signedMinor)
        val (_,up)=append(zero,request(3,ManualAssetAction.Estimate(Long.MAX_VALUE)))
        assertEquals(Long.MAX_VALUE,up.state.valueMinor)
        val (_,sold)=append(start,request(2,ManualAssetAction.Dispose(Long.MAX_VALUE,bank.id)))
        assertEquals(listOf(Long.MAX_VALUE,-Long.MAX_VALUE),sold.journal!!.postings.map { it.signedMinor })
        assertTrue(runCatching { Valuator.total(listOf(Money(Long.MAX_VALUE,Currency.EUR),Money(8750,Currency.EUR)),Currency.EUR,null) }.exceptionOrNull() is ArithmeticException)
    }

    @Test fun negativeValuesAndFutureOrUnrepresentableDatesAreRejected() {
        fails { created(-1) };fails { ManualAssets.normalize(header.copy(costBasisMinor=-1)) }
        val start=created()
        fails { append(start,request(2,ManualAssetAction.Estimate(-1))) }
        fails { append(start,request(2,ManualAssetAction.Dispose(-1,bank.id))) }
        fails { append(start,request(2,ManualAssetAction.Estimate(1),time=at.plusSeconds(3),recorded=at.plusSeconds(2))) }
        fails { append(start,request(2,ManualAssetAction.Estimate(1),time=Instant.MAX,recorded=Instant.MAX)) }
        fails { append(start,request(2,ManualAssetAction.Estimate(1),time=at.plusSeconds(2).plusNanos(1),recorded=at.plusSeconds(3))) }
    }

    @Test fun revisionsOrderSameTimestampAndEarlierActiveDatesAreRejected() {
        val start=created()
        val (same,change)=append(start,request(2,ManualAssetAction.Estimate(120000),time=at.plusSeconds(1)))
        assertEquals(2,change.state.revision);assertEquals(at.plusSeconds(1),change.state.effectiveAt)
        fails { append(same,request(3,ManualAssetAction.Estimate(130000),time=at)) }
        fails { append(same,request(3,ManualAssetAction.Dispose(1,bank.id),time=at)) }
        fails { append(same,request(3,ManualAssetAction.Estimate(1),expected=1)) }
        fails { append(start,request(3,ManualAssetAction.Create(1),expected=1)) }
    }

    @Test fun disposedHoldingRequiresVoidBeforeAnotherEstimateOrDisposal() {
        val sold=append(created(),request(2,ManualAssetAction.Dispose(125000,bank.id))).first
        fails { append(sold,request(3,ManualAssetAction.Estimate(1))) }
        fails { append(sold,request(3,ManualAssetAction.Dispose(1,bank.id))) }
        val (reopened,undo)=append(sold,request(3,ManualAssetAction.Void(2,"Wrong sale")))
        assertFalse(undo.state.disposed);assertEquals(100000L,undo.state.valueMinor);assertNull(undo.state.disposal)
        assertEquals(110000L,append(reopened,request(4,ManualAssetAction.Estimate(110000))).second.state.valueMinor)
    }

    @Test fun undoEligibilityExcludesCreateVoidAlreadyVoidedAndNonlatestActiveEvent() {
        val start=created()
        fails { append(start,request(2,ManualAssetAction.Void(1,"Initial recognition"))) }
        val estimated=append(start,request(2,ManualAssetAction.Estimate(120000))).first
        val twice=append(estimated,request(3,ManualAssetAction.Estimate(130000))).first
        fails { append(twice,request(4,ManualAssetAction.Void(2,"Older estimate"))) }
        val (undone,change)=append(twice,request(4,ManualAssetAction.Void(3,"Latest estimate")))
        assertEquals(120000L,change.state.valueMinor);assertEquals(2,change.state.undoRevision)
        fails { append(undone,request(5,ManualAssetAction.Void(3,"Twice"))) }
        fails { append(undone,request(5,ManualAssetAction.Void(4,"Void a void"))) }
        fails { append(undone,request(5,ManualAssetAction.Void(2,"  "))) }
        assertEquals(100000L,append(undone,request(5,ManualAssetAction.Void(2,"Undo previous estimate"))).second.state.valueMinor)
    }

    @Test fun voidUsesOriginalEffectiveTimeAndArchivedCashWithoutUnarchiving() {
        val saleRequest=request(2,ManualAssetAction.Dispose(125000,bank.id))
        val sold=append(created(),saleRequest).first
        val archived=accounts().map { if(it.id==bank.id)it.copy(archived=true)else it }
        val correction=request(3,ManualAssetAction.Void(2,"Wrong sale"),time=saleRequest.effectiveAt,recorded=at.plusSeconds(999))
        val (book,change)=append(sold,correction,rows=archived)
        val original=sold.journals.last();val reversal=change.journal!!
        assertEquals(EntryKind.REVERSAL,reversal.kind);assertEquals(original.id,reversal.reversesId)
        assertEquals(original.occurredAt,reversal.occurredAt)
        assertEquals(original.occurredAt,change.event.request.effectiveAt)
        assertEquals(original.postings.map { it.copy(signedMinor=-it.signedMinor) },reversal.postings)
        assertEquals(correction.recordedAt,change.event.request.recordedAt)
        assertEquals("Wrong sale",(change.event.request.action as ManualAssetAction.Void).reason)
        assertTrue(archived.single { it.id==bank.id }.archived)
        validate(book,rows=archived)
    }

    @Test fun disposalRejectsArchivedForeignLiabilityAndManagedCashDestinations() {
        val start=created()
        val invalid=listOf(bank.copy(archived=true),bank.copy(currency=Currency.USD),bank.copy(type=AccountType.LIABILITY),ManualAssets.account(header))
        for(destination in invalid)fails { append(start,request(2,ManualAssetAction.Dispose(1,destination.id)),rows=accounts().filter { it.id!=destination.id }+destination) }
    }

    @Test fun exactRetryPrecedesExpectedRevisionAndChangedRequestNeverReusesIdentity() {
        val r=request(2,ManualAssetAction.Estimate(120000))
        val (estimated,first)=append(created(),r)
        val newer=append(estimated,request(3,ManualAssetAction.Estimate(130000))).first
        val retry=ManualAssets.prepare(header,newer.events,r,accounts(),newer.journals)
        assertTrue(retry.replayed);assertEquals(first.event,retry.event);assertEquals(first.journal,retry.journal)
        assertEquals(3,retry.state.revision);assertEquals(130000L,retry.state.valueMinor)
        for(changed in listOf(r.copy(action=ManualAssetAction.Estimate(120001)),r.copy(expectedRevision=2),r.copy(effectiveAt=r.effectiveAt.minusSeconds(1)),r.copy(recordedAt=r.recordedAt.plusSeconds(1)),r.copy(evidenceId="evidence"),r.copy(journalId="30000000-0000-4000-8000-999999999999"),r.copy(eventId="20000000-0000-4000-8000-999999999999")))fails { ManualAssets.prepare(header,newer.events,changed,accounts(),newer.journals) }
    }

    @Test fun priorReceiptRequiresExactReviewedFactsAndHistoricalConsentSurvivesReversal() {
        val prior=Ledger.payment("receipt","receipt",bank,income,Money(125000,Currency.EUR),EntryKind.INCOME,"Other receipt",at)
        val start=created().let { it.copy(journals=it.journals+prior) }
        val r=request(2,ManualAssetAction.Dispose(125000,bank.id))
        fails { append(start,r) }
        val consent=ManualReceiptConsent(listOf(prior),"Reviewed: genuinely separate receipt")
        val reviewed=r.copy(action=ManualAssetAction.Dispose(125000,bank.id,consent))
        val (sold,first)=append(start,reviewed)
        assertEquals(consent,(first.event.request.action as ManualAssetAction.Dispose).receiptConsent)
        for(bad in listOf(consent.copy(reason=" "),consent.copy(entries=emptyList()),consent.copy(entries=listOf(prior.copy(note="changed"))),consent.copy(entries=listOf(prior,prior)),consent.copy(entries=listOf(prior,prior.copy(id="extra")))))fails { append(start,r.copy(action=ManualAssetAction.Dispose(125000,bank.id,bad))) }
        val later=sold.copy(journals=sold.journals+prior.reversal("reverse-receipt",prior.occurredAt))
        validate(later)
        assertTrue(ManualAssets.prepare(header,later.events,reviewed,accounts(),later.journals).replayed)
        fails { ManualAssets.prepare(header,later.events,reviewed.copy(action=ManualAssetAction.Dispose(125000,bank.id,consent.copy(reason="Changed explanation"))),accounts(),later.journals) }
    }

    @Test fun laterReceiptCandidatesAreExistingTransferReviewWithinTwentyFourHours() {
        val sale=append(created(),request(2,ManualAssetAction.Dispose(125000,bank.id))).second.journal!!
        assertEquals(listOf(sale),RecordMatcher.possible(listOf(sale),bank.id,Money(125000,Currency.EUR),EntryKind.INCOME,sale.occurredAt.plusSeconds(86400)))
        assertTrue(RecordMatcher.possible(listOf(sale),bank.id,Money(125000,Currency.EUR),EntryKind.INCOME,sale.occurredAt.plusSeconds(86401)).isEmpty())
        assertTrue(RecordMatcher.possible(listOf(sale),bank.id,Money(125001,Currency.EUR),EntryKind.INCOME,sale.occurredAt).isEmpty())
    }

    @Test fun nativeHistoryIncludesEachEstimateOnceAndUndoRestoresOriginalHistory() {
        val t=Instant.parse("2026-10-20T10:00:00Z")
        val initial=append(Book(),request(1,ManualAssetAction.Create(100000),time=t,recorded=t)).first
        val estimated=append(initial,request(2,ManualAssetAction.Estimate(120000),time=t.plusSeconds(86400),recorded=t.plusSeconds(86400))).first
        val sold=append(estimated,request(3,ManualAssetAction.Dispose(125000,bank.id),time=t.plusSeconds(172800),recorded=t.plusSeconds(172800))).first
        fun history(b:Book)=BalanceHistory.daily(accounts(),b.journals,emptyList(),Currency.EUR,LocalDate.parse("2026-10-20"),LocalDate.parse("2026-10-22"),zone=ZoneOffset.UTC,asOf=t.plusSeconds(259200)).map { it.total.minor }
        assertEquals(listOf(100000L,120000L,125000L),history(sold))
        val restored=append(sold,request(4,ManualAssetAction.Void(3,"Wrong sale"),time=t.plusSeconds(172800),recorded=t.plusSeconds(259200))).first
        assertEquals(listOf(100000L,120000L,120000L),history(restored))
    }

    @Test fun headerNormalizationRetainsUnknownBasisAndBoundsPositiveDecimalUnits() {
        val clean=ManualAssets.normalize(header.copy(name="  Gold holding  ",units="٢٫٥٠٠٠",unitLabel=" oz "))
        assertEquals("Gold holding",clean.name);assertEquals("2.5",clean.units);assertEquals("oz",clean.unitLabel)
        assertEquals(managedId,ManualAssets.account(clean).id);assertEquals(AccountType.ASSET,ManualAssets.account(clean).type)
        assertEquals(equityId,ManualAssets.equity(Currency.EUR).id);assertEquals(AccountType.EQUITY,ManualAssets.equity(Currency.EUR).type)
        for(units in listOf("0","-1","1e3","0.000000000000000000001","1".repeat(31)))fails { ManualAssets.normalize(header.copy(units=units)) }
        for(h in listOf(header.copy(id="not-a-uuid"),header.copy(id="ABCDEF00-0000-4000-8000-000000000001"),header.copy(name=" "),header.copy(name="x".repeat(81)),header.copy(units=null,unitLabel="oz"),header.copy(unitLabel=null),header.copy(unitLabel="x".repeat(81))))fails { ManualAssets.normalize(h) }
    }

    @Test fun validatorRejectsSequenceIdentityOwnershipAndExactJournalForgeries() {
        val b=append(created(),request(2,ManualAssetAction.Estimate(120000))).first
        validate(b)
        val last=b.events.last();val journal=b.journals.last()
        validate(b.copy(events=b.events.reversed(),journals=b.journals.reversed()))
        for(events in listOf(b.events+last,b.events.drop(1),listOf(b.events.first(),last.copy(revision=3)),listOf(b.events.first(),last.copy(assetId="10000000-0000-4000-8000-000000000099")),listOf(b.events.first(),last.copy(journalId=null))))fails { validate(b.copy(events=events)) }
        for(forged in listOf(journal.copy(kind=EntryKind.INCOME),journal.copy(occurredAt=journal.occurredAt.plusMillis(1)),journal.copy(evidenceId="other"),journal.copy(fxSnapshotId="unexpected"),journal.copy(reversesId=b.journals.first().id),journal.copy(idempotencyKey="foreign"),journal.copy(postings=listOf(Posting(managedId,20001,Currency.EUR),Posting(equityId,-20001,Currency.EUR))),journal.copy(postings=journal.postings+Posting(bank.id,0,Currency.EUR))))fails { validate(b.copy(journals=listOf(b.journals.first(),forged))) }
        fails { validate(b.copy(journals=b.journals.dropLast(1))) }
        fails { validate(b,rows=accounts().filter { it.id!=managedId }) }
        fails { validate(b,rows=accounts().map { if(it.id==managedId)it.copy(name="Forged")else it }) }
        val orphan=JournalEntry("orphan","orphan",EntryKind.ADJUSTMENT,at,"",listOf(Posting(managedId,1,Currency.EUR),Posting(equityId,-1,Currency.EUR)))
        fails { validate(b.copy(journals=b.journals+orphan)) }
        fails { ManualAssets.validate(emptyList(),emptyList(),accounts(),b.journals) }
    }

    @Test fun globalValidatorRejectsDuplicateOperationKeysAndUnownedReservedRows() {
        val first=created()
        val secondHeader=header.copy(id="10000000-0000-4000-8000-000000000002",name="Second holding")
        val second=append(Book(),request(11,ManualAssetAction.Create(100000),expected=0).copy(operationKey=first.events.single().request.operationKey),secondHeader).first
        val rows=accounts()+ManualAssets.account(secondHeader)
        fails { ManualAssets.validate(listOf(header,secondHeader),first.events+second.events,rows,first.journals+second.journals) }
        fails { validate(first,rows=accounts()+Account("managed:future:reserved","Forged",Currency.EUR,AccountType.ASSET)) }
        fails { validate(first,rows=accounts()+ManualAssets.equity(Currency.USD)) }
        val foreign=Ledger.payment("foreign","manual-asset:40000000-0000-4000-8000-999999999999",bank,income,Money(1,Currency.EUR),EntryKind.INCOME,"",at)
        fails { validate(first.copy(journals=first.journals+foreign)) }
    }

    @Test fun fundingPredicateReservesAllManagedPurposesWithoutHidingOrdinaryAssets() {
        for(id in listOf(managedId,"managed:receivable:future","managed:unrecognized")) {
            assertTrue(Ledger.isManagedAccountId(id));assertFalse(Ledger.isFundingAccount(bank.copy(id=id)))
        }
        for(a in listOf(bank,bank.copy(id="gold-account"),bank.copy(type=AccountType.LIABILITY))) {
            assertFalse(Ledger.isManagedAccountId(a.id));assertTrue(Ledger.isFundingAccount(a))
            assertFalse(Ledger.isFundingAccount(a.copy(archived=true)))
        }
        for(type in listOf(AccountType.EQUITY,AccountType.INCOME,AccountType.EXPENSE,AccountType.CLEARING))assertFalse(Ledger.isFundingAccount(bank.copy(type=type)))
    }

    @Test fun prospectiveCashOverflowIsRejectedWithoutChangingInputs() {
        val opening=JournalEntry("bank-opening","bank-opening",EntryKind.OPENING,at,"",listOf(Posting(bank.id,1,Currency.EUR),Posting("ordinary-equity",-1,Currency.EUR)))
        val rows=accounts()+Account("ordinary-equity","Ordinary equity",Currency.EUR,AccountType.EQUITY)
        val initial=created(0).let { it.copy(journals=it.journals+opening) }
        val before=initial.copy()
        assertTrue(runCatching { append(initial,request(2,ManualAssetAction.Dispose(Long.MAX_VALUE,bank.id)),rows=rows) }.exceptionOrNull() is ArithmeticException)
        assertEquals(before,initial)
    }

    @Test fun callerProvidedIdsAndEvidenceSurvivePreparationAndExactReversal() {
        val r=request(2,ManualAssetAction.Estimate(120000)).copy(evidenceId="evidence-estimate")
        val (estimated,change)=append(created(),r)
        assertEquals(r.eventId,change.event.request.eventId);assertEquals(r.journalId,change.event.journalId)
        assertEquals(r.journalId,change.journal!!.id);assertEquals(r.operationKey,change.journal!!.idempotencyKey)
        assertEquals(r.effectiveAt,change.journal!!.occurredAt);assertEquals(r.evidenceId,change.journal!!.evidenceId)
        val correction=request(3,ManualAssetAction.Void(2,"Wrong estimate")).copy(evidenceId="evidence-correction")
        val (book,undo)=append(estimated,correction)
        assertEquals(correction.journalId,undo.journal!!.id);assertEquals(correction.operationKey,undo.journal!!.idempotencyKey)
        assertEquals(r.journalId,undo.journal!!.reversesId);assertEquals(correction.evidenceId,undo.journal!!.evidenceId)
        validate(book)
    }

    @Test fun laterSeparateReceiptDoesNotInvalidateHistoricalDisposalConsent() {
        val prior=Ledger.payment("prior-receipt","prior-receipt",bank,income,Money(125000,Currency.EUR),EntryKind.INCOME,"Reviewed other receipt",at)
        val initial=created().let { it.copy(journals=it.journals+prior) }
        val consent=ManualReceiptConsent(listOf(prior),"Reviewed as a separate receipt")
        val sold=append(initial,request(2,ManualAssetAction.Dispose(125000,bank.id,consent))).first
        val later=Ledger.payment("later-receipt","later-receipt",bank,income,Money(125000,Currency.EUR),EntryKind.INCOME,"Later separate receipt",at.plusSeconds(3))
        val result=runCatching { validate(sold.copy(journals=sold.journals+later)) }
        assertTrue("Later unrelated receipt must preserve the original disposal: ${result.exceptionOrNull()}",result.isSuccess)
    }

    @Test fun maximumHoldingAndOrdinaryBankBalanceRemainValidDespiteCombinedWealthOverflow() {
        val ordinaryEquity=Account("bank-equity","Bank equity",Currency.EUR,AccountType.EQUITY)
        val opening=JournalEntry("bank-opening","bank-opening",EntryKind.OPENING,at,"Ordinary opening",listOf(Posting(bank.id,8750,Currency.EUR),Posting(ordinaryEquity.id,-8750,Currency.EUR)))
        val rows=accounts()+ordinaryEquity
        val result=runCatching {
            val initial=append(Book(journals=listOf(opening)),request(1,ManualAssetAction.Create(Long.MAX_VALUE)),rows=rows).first
            validate(initial,rows=rows)
        }
        assertTrue("Valid individual balances must not be refused for combined wealth overflow: ${result.exceptionOrNull()}",result.isSuccess)
    }

    @Test fun exactDisposalRetrySurvivesLaterCashDestinationArchive() {
        val operation=request(2,ManualAssetAction.Dispose(125000,bank.id))
        val (sold,first)=append(created(),operation)
        val archived=accounts().map { if(it.id==bank.id)it.copy(archived=true)else it }
        val result=runCatching { ManualAssets.prepare(header,sold.events,operation,archived,sold.journals) }
        assertTrue("Exact disposal retry must precede fresh active-funding checks: ${result.exceptionOrNull()}",result.isSuccess)
        val retry=result.getOrThrow()
        assertTrue(retry.replayed);assertEquals(first.event,retry.event);assertEquals(first.journal,retry.journal)
    }
    @Test fun singleHoldingPreparationKeepsOtherManagedHoldingsAndSharedEquity() {
        val first=created()
        val other=header.copy(id="10000000-0000-4000-8000-000000000002",name="Other holding")
        val rows=accounts()+ManualAssets.account(other)
        val operation=request(10,ManualAssetAction.Create(70000),expected=0)
        val result=runCatching { ManualAssets.prepare(other,emptyList(),operation,rows,first.journals) }
        assertTrue("Single-holding preparation must accept other owned journals: ${result.exceptionOrNull()}",result.isSuccess)
        val change=result.getOrThrow()
        val events=first.events+change.event;val journals=first.journals+listOfNotNull(change.journal)
        ManualAssets.validate(listOf(header,other),events,rows,journals)
        val estimate=ManualAssets.prepare(header,first.events,request(11,ManualAssetAction.Estimate(120000),expected=1),rows,journals)
        assertEquals(120000L,estimate.state.valueMinor)
    }
}
