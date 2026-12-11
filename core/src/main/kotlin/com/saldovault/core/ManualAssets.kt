package com.saldovault.core

import java.time.Instant
import java.math.BigDecimal
import java.util.UUID

enum class ManualAssetKind { PROPERTY, INVESTMENT, DEPOSIT, GOLD, OTHER }

data class ManualAssetHeader(
    val id:String,val name:String,val kind:ManualAssetKind,val currency:Currency,
    val costBasisMinor:Long?=null,val units:String?=null,val unitLabel:String?=null
)

data class ManualReceiptConsent(val entries:List<JournalEntry>,val reason:String)

sealed interface ManualAssetAction {
    data class Create(val valueMinor:Long):ManualAssetAction
    data class Estimate(val valueMinor:Long):ManualAssetAction
    data class Dispose(val proceedsMinor:Long,val destinationAccountId:String,val receiptConsent:ManualReceiptConsent?=null):ManualAssetAction
    data class Void(val targetRevision:Int,val reason:String):ManualAssetAction
}

data class ManualAssetRequest(
    val eventId:String,val journalId:String,val operationKey:String,val expectedRevision:Int,
    val effectiveAt:Instant,val recordedAt:Instant,val action:ManualAssetAction,val evidenceId:String?=null
)

data class ManualAssetEvent(val assetId:String,val revision:Int,val request:ManualAssetRequest,val journalId:String?)

data class ManualAssetDisposal(val carryingMinor:Long,val proceedsMinor:Long,val costBasisMinor:Long?,val gainMinor:Long?)

data class ManualAssetState(
    val valueMinor:Long,val disposed:Boolean,val revision:Int,val undoRevision:Int?,
    val effectiveAt:Instant,val disposal:ManualAssetDisposal?
)

data class ManualAssetChange(val event:ManualAssetEvent,val journal:JournalEntry?,val state:ManualAssetState,val replayed:Boolean)

object ManualAssets {
    internal fun valuationEntry(header:ManualAssetHeader,currentMinor:Long,newMinor:Long,journalId:String,operationKey:String,effectiveAt:Instant,evidenceId:String?=null):JournalEntry? {
        require(currentMinor>=0&&newMinor>=0)
        val difference=Math.subtractExact(newMinor,currentMinor)
        if(difference==0L)return null
        return JournalEntry(journalId,operationKey,EntryKind.ADJUSTMENT,effectiveAt,header.name,listOf(
            Posting("managed:wealth:${header.id}",difference,header.currency),
            Posting("system:valuation:${header.currency}",Math.negateExact(difference),header.currency)
        ),evidenceId=evidenceId)
    }

    fun normalize(header:ManualAssetHeader):ManualAssetHeader {
        uuid(header.id)
        require(header.costBasisMinor==null||header.costBasisMinor>=0)
        require((header.units==null)==(header.unitLabel==null))
        val units=header.units?.let {
            val raw=Digits.normalize(it).trim()
            require(raw.length<=80&&raw.matches(Regex("\\d+(?:\\.\\d+)?")))
            val value=BigDecimal(raw)
            require(value.signum()>0&&value.precision()<=30&&value.scale()<=20)
            value.stripTrailingZeros().toPlainString()
        }
        return header.copy(name=text(header.name,80),units=units,unitLabel=header.unitLabel?.let { text(it,80) })
    }
    fun account(header:ManualAssetHeader)=normalize(header).let { Account("managed:wealth:${it.id}",it.name,it.currency,AccountType.ASSET) }
    fun ownsAccount(id: String) = id.startsWith("managed:wealth:") || id.startsWith("system:valuation:")
    private fun checksReservedAccount(id: String) = ownsAccount(id) ||
        (Ledger.isManagedAccountId(id) && !Reimbursements.ownsAccount(id))
    fun equity(currency:Currency)=Account("system:valuation:$currency","Valuation",currency,AccountType.EQUITY)

    fun prepare(header:ManualAssetHeader,events:List<ManualAssetEvent>,request:ManualAssetRequest,accounts:List<Account>,entries:List<JournalEntry>):ManualAssetChange {
        val h=normalize(header);val r=normalizeRequest(request)
        val history=changes(h,events)
        checkAsset(h,history,accounts,entries)
        history.singleOrNull { it.event.request.operationKey==r.operationKey }?.let {
            require(it.event.request==r) { "Operation identity was already used with different details" }
            return it.copy(state=history.last().state,replayed=true)
        }
        require(r.expectedRevision==history.size) { "The holding changed; review it again" }
        require(r.eventId!=h.id)
        require(history.none { it.event.request.eventId==r.eventId||it.event.request.journalId==r.journalId })
        require(entries.none { it.id==r.journalId||it.idempotencyKey==r.operationKey })
        if(r.action is ManualAssetAction.Dispose) {
            val cash=requireNotNull(accounts.singleOrNull { it.id==r.action.destinationAccountId })
            require(Ledger.isFundingAccount(cash)&&!cash.id.startsWith("system:valuation:")&&cash.type==AccountType.ASSET&&cash.currency==h.currency)
            val candidates=if(r.action.proceedsMinor==0L)emptyList()else RecordMatcher.possible(entries,cash.id,Money(r.action.proceedsMinor,h.currency),EntryKind.INCOME,r.effectiveAt)
            val reviewed=r.action.receiptConsent?.entries?:emptyList()
            require(candidates.sortedBy { it.id }.map(::canonicalJournal)==reviewed) { "Review the exact current possible receipts before recording separate proceeds" }
        }
        val provisional=ManualAssetEvent(h.id,Math.addExact(history.size,1),r,null)
        val candidate=changes(h,events+provisional,checkLinks=false).last()
        val linked=candidate.event.copy(journalId=candidate.journal?.id)
        val prospective=entries+listOfNotNull(candidate.journal)
        candidate.journal?.validate(accounts.associateBy { it.id })
        val finalHistory=changes(h,events+linked)
        checkAsset(h,finalHistory,accounts,prospective)
        return finalHistory.last()
    }

    /** Remove a selected mistaken transaction and rederive balanced subsequent entries.
     * Initial recognition removes the entire holding; a reversed event removes its paired void.
     * A void itself is not independently deletable (it could invalidate later events).
     */
    fun withoutEvent(header:ManualAssetHeader,events:List<ManualAssetEvent>,revision:Int):List<ManualAssetChange> {
        val h=normalize(header)
        changes(h,events)
        val selected=events.single { it.revision==revision }
        require(selected.request.action !is ManualAssetAction.Void)
        if(selected.request.action is ManualAssetAction.Create)return emptyList()
        val remaining=events.sortedBy { it.revision }.filterNot {
            it.revision==revision||(it.request.action as? ManualAssetAction.Void)?.targetRevision==revision
        }
        val revisions=remaining.mapIndexed { idx,event->event.revision to idx+1 }.toMap()
        val reindexed=remaining.mapIndexed { idx,event->
            val action=event.request.action.let { if(it is ManualAssetAction.Void)it.copy(targetRevision=revisions.getValue(it.targetRevision))else it }
            event.copy(revision=idx+1,request=event.request.copy(expectedRevision=idx,action=action),journalId=null)
        }
        return changes(h,reindexed,checkLinks=false).map { it.copy(event=it.event.copy(journalId=it.journal?.id)) }
    }

    fun replay(header:ManualAssetHeader,events:List<ManualAssetEvent>):ManualAssetState {
        val history=changes(normalize(header),events)
        require(history.isNotEmpty()) { "Initial recognition is missing" }
        return history.last().state
    }

    fun validate(headers:List<ManualAssetHeader>,events:List<ManualAssetEvent>,accounts:List<Account>,entries:List<JournalEntry>) {
        require(headers.all { normalize(it)==it })
        require(headers.map { it.id }.distinct().size==headers.size)
        require(accounts.map { it.id }.distinct().size==accounts.size)
        require(entries.map { it.id }.distinct().size==entries.size&&entries.map { it.idempotencyKey }.distinct().size==entries.size)
        require(events.map { it.request.eventId }.distinct().size==events.size)
        require(events.map { it.request.journalId }.distinct().size==events.size)
        require(events.map { it.request.operationKey }.distinct().size==events.size)
        val headerIds=headers.map { it.id }.toSet()
        require(events.all { it.assetId in headerIds&&it.request.eventId !in headerIds })
        val ownedAccounts=(headers.map(::account)+headers.map { equity(it.currency) }).associateBy { it.id }
        require(ownedAccounts.all { (id,row)->accounts.singleOrNull { it.id==id }==row })
        require(accounts.filter { checksReservedAccount(it.id) }.all { ownedAccounts[it.id]==it })
        val expected=headers.flatMap { h->
            val history=changes(h,events.filter { it.assetId==h.id })
            require(history.isNotEmpty()) { "Initial recognition is missing" }
            checkAsset(h,history,accounts,entries)
            history.mapNotNull { it.journal }
        }
        val ownedJournalIds=expected.map { it.id }.toSet()
        val plannedJournalIds=events.map { it.request.journalId }.toSet()
        val operationKeys=events.map { it.request.operationKey }.toSet()
        for(entry in entries)if(entry.id in plannedJournalIds||entry.idempotencyKey in operationKeys||entry.idempotencyKey.startsWith("manual-asset:")||entry.reversesId?.let(ownedJournalIds::contains)==true||entry.postings.any { checksReservedAccount(it.accountId) }) {
            require(entry.id in ownedJournalIds) { "Unowned manual asset journal" }
        }
    }

    private fun changes(header:ManualAssetHeader,events:List<ManualAssetEvent>,checkLinks:Boolean=true):List<ManualAssetChange> {
        val ordered=events.sortedBy { it.revision }
        require(ordered.map { it.request.operationKey }.distinct().size==ordered.size)
        require(ordered.map { it.request.eventId }.distinct().size==ordered.size)
        require(ordered.map { it.request.journalId }.distinct().size==ordered.size)
        val result=mutableListOf<ManualAssetChange>();val active=mutableListOf<ManualAssetChange>()
        var current:ManualAssetState?=null
        for((index,event) in ordered.withIndex()) {
            val r=normalizeRequest(event.request)
            require(event.assetId==header.id&&event.revision==index+1&&r.expectedRevision==index&&r==event.request)
            val prior=current
            val state:ManualAssetState;val journal:JournalEntry?
            when(val action=r.action) {
                is ManualAssetAction.Create->{
                    require(index==0)
                    state=ManualAssetState(action.valueMinor,false,event.revision,null,r.effectiveAt,null)
                    journal=valuationEntry(header,0,action.valueMinor,r.journalId,r.operationKey,r.effectiveAt,r.evidenceId)
                }
                is ManualAssetAction.Estimate->{
                    val previous=requireNotNull(prior)
                    require(!previous.disposed&&r.effectiveAt>=previous.effectiveAt)
                    state=ManualAssetState(action.valueMinor,false,event.revision,event.revision,r.effectiveAt,null)
                    journal=valuationEntry(header,previous.valueMinor,action.valueMinor,r.journalId,r.operationKey,r.effectiveAt,r.evidenceId)
                }
                is ManualAssetAction.Dispose->{
                    val previous=requireNotNull(prior)
                    require(!previous.disposed&&r.effectiveAt>=previous.effectiveAt)
                    val disposal=ManualAssetDisposal(previous.valueMinor,action.proceedsMinor,header.costBasisMinor,header.costBasisMinor?.let { Math.subtractExact(action.proceedsMinor,it) })
                    state=ManualAssetState(0,true,event.revision,event.revision,r.effectiveAt,disposal)
                    val legs=listOf(Posting(action.destinationAccountId,action.proceedsMinor,header.currency),Posting("managed:wealth:${header.id}",Math.negateExact(previous.valueMinor),header.currency),Posting("system:valuation:${header.currency}",Math.subtractExact(previous.valueMinor,action.proceedsMinor),header.currency)).filter { it.signedMinor!=0L }
                    journal=if(legs.isEmpty())null else JournalEntry(r.journalId,r.operationKey,EntryKind.TRANSFER,r.effectiveAt,header.name,legs,evidenceId=r.evidenceId)
                }
                is ManualAssetAction.Void->{
                    val target=requireNotNull(active.lastOrNull())
                    require(target.event.revision==action.targetRevision&&target.event.request.action !is ManualAssetAction.Create)
                    require(r.effectiveAt==target.event.request.effectiveAt)
                    active.removeAt(active.lastIndex)
                    val restored=requireNotNull(active.lastOrNull())
                    state=restored.state.copy(revision=event.revision,undoRevision=restored.event.revision.takeUnless { restored.event.request.action is ManualAssetAction.Create })
                    journal=target.journal?.let { original->original.copy(id=r.journalId,idempotencyKey=r.operationKey,kind=EntryKind.REVERSAL,occurredAt=original.occurredAt,note="Reversed: ${action.reason}",postings=original.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) },evidenceId=r.evidenceId,reversesId=original.id) }
                }
            }
            if(checkLinks)require(event.journalId==journal?.id)
            val change=ManualAssetChange(event,journal,state,false)
            if(r.action !is ManualAssetAction.Void)active+=change
            current=state;result+=change
        }
        return result
    }

    private fun checkAsset(header:ManualAssetHeader,history:List<ManualAssetChange>,accounts:List<Account>,entries:List<JournalEntry>) {
        require(accounts.map { it.id }.distinct().size==accounts.size)
        require(entries.map { it.id }.distinct().size==entries.size&&entries.map { it.idempotencyKey }.distinct().size==entries.size)
        val asset=account(header);val valuation=equity(header.currency)
        val accountMap=accounts.associateBy { it.id }
        require(accountMap[asset.id]==asset&&accountMap[valuation.id]==valuation)
        // Historical journals retain cash accounts that may have been archived after posting.
        val historicalAccounts=accountMap.mapValues { it.value.copy(archived=false) }
        val expected=history.mapNotNull { it.journal }
        for(journal in expected) {
            val actual=requireNotNull(entries.singleOrNull { it.id==journal.id }) { "Owned journal is missing" }
            require(canonicalJournal(actual)==canonicalJournal(journal)) { "Owned journal differs from its event" }
            actual.validate(historicalAccounts)
        }
        val journalIds=expected.map { it.id }.toSet()
        val plannedIds=history.map { it.event.request.journalId }.toSet()
        val keys=history.map { it.event.request.operationKey }.toSet()
        require(entries.filter { it.id in plannedIds||it.idempotencyKey in keys||it.reversesId?.let(journalIds::contains)==true||it.postings.any { p->p.accountId==asset.id } }.all { it.id in journalIds }) { "Unowned holding journal" }
        for(change in history) {
            val action=change.event.request.action
            if(action is ManualAssetAction.Dispose) {
                val cash=requireNotNull(accountMap[action.destinationAccountId])
                require(!Ledger.isManagedAccountId(cash.id)&&!cash.id.startsWith("system:valuation:")&&cash.type==AccountType.ASSET&&cash.currency==header.currency)
                action.receiptConsent?.entries?.forEach { snapshot->
                    require(snapshot.id!=change.journal?.id)
                    require(entries.singleOrNull { it.id==snapshot.id }?.let(::canonicalJournal)==snapshot) { "Reviewed receipt facts changed" }
                    snapshot.validate(historicalAccounts)
                    require(RecordMatcher.possible(listOf(snapshot),cash.id,Money(action.proceedsMinor,header.currency),EntryKind.INCOME,change.event.request.effectiveAt).size==1)
                }
            }
        }
        val touched=expected.flatMap { it.postings }.map { it.accountId }.toSet()+asset.id+valuation.id
        touched.forEach { Ledger.balance(it,entries) }
        require(Ledger.balance(asset.id,entries)==(history.lastOrNull()?.state?.valueMinor?:0L)) { "Holding carrying balance differs from its events" }
    }

    private fun normalizeRequest(request:ManualAssetRequest):ManualAssetRequest {
        uuid(request.eventId);uuid(request.journalId)
        require(request.operationKey.startsWith("manual-asset:"));uuid(request.operationKey.removePrefix("manual-asset:"))
        require(request.expectedRevision>=0)
        for(time in listOf(request.effectiveAt,request.recordedAt))require(Instant.ofEpochMilli(time.toEpochMilli())==time) { "Use supported whole-millisecond timestamps" }
        require(request.effectiveAt<=request.recordedAt)
        request.evidenceId?.let { require(text(it,200)==it) }
        val action=when(val action=request.action) {
            is ManualAssetAction.Create->{require(action.valueMinor>=0);action}
            is ManualAssetAction.Estimate->{require(action.valueMinor>=0);action}
            is ManualAssetAction.Dispose->{
                require(action.proceedsMinor>=0&&text(action.destinationAccountId,200)==action.destinationAccountId)
                val consent=action.receiptConsent?.let {
                    require(action.proceedsMinor>0&&it.entries.isNotEmpty()&&it.entries.map { e->e.id }.distinct().size==it.entries.size)
                    ManualReceiptConsent(it.entries.map(::canonicalJournal).sortedBy { e->e.id },text(it.reason,500))
                }
                action.copy(receiptConsent=consent)
            }
            is ManualAssetAction.Void->{require(action.targetRevision>0);action.copy(reason=text(action.reason,500))}
        }
        return request.copy(action=action)
    }

    private fun canonicalJournal(entry:JournalEntry)=entry.copy(postings=entry.postings.sortedWith(compareBy<Posting>({it.accountId},{it.currency.name},{it.signedMinor},{it.categoryId})))
    private fun uuid(value:String) { require(UUID.fromString(value).toString()==value) { "Use a canonical UUID" } }
    private fun text(value:String,limit:Int):String {
        val clean=value.trim()
        require(clean.isNotEmpty()&&value.length<=limit&&clean.none { it.isISOControl() })
        return clean
    }
}
