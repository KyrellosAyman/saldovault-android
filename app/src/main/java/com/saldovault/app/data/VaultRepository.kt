package com.saldovault.app.data

import androidx.room.withTransaction
import com.saldovault.core.*
import com.saldovault.core.ManualAssets as AssetLedger
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import java.math.BigInteger

private class LedgerWrite(val database:VaultDatabase):AbstractCoroutineContextElement(Key) {
    companion object Key:CoroutineContext.Key<LedgerWrite>
    val accounts=mutableSetOf<String>()
}

/** Corrections can briefly exceed the range between their reversal and replacement. */
internal suspend fun <T> VaultRepository.ledgerTransaction(block:suspend ()->T):T=db.withTransaction {
    if(currentCoroutineContext()[LedgerWrite]?.database===db)return@withTransaction block()
    val write=LedgerWrite(db)
    withContext(write) {
        val result=block()
        write.accounts.forEach { account->
            require(exactBalance(account).bitLength()<=63) { "Balance exceeds supported integer range" }
        }
        result
    }
}

data class VaultState(val accounts:List<AccountRow> = emptyList(),val entries:List<JournalEntry> = emptyList(),val documents:List<DocumentRow> = emptyList()) {
    private val documentsById by lazy(LazyThreadSafetyMode.PUBLICATION) { documents.associateBy { it.id } }
    private val balancesByAccount by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildMap<String,BigInteger> {
            for(entry in this@VaultState.entries)for(posting in entry.postings) {
                val id=posting.accountId
                put(id,getOrDefault(id,BigInteger.ZERO)+BigInteger.valueOf(posting.signedMinor))
            }
        }
    }
    fun docs(kind:String)=documents.filter { it.kind==kind }
    fun setting(id:String,default:String)=documentsById["setting:$id"]?.payload?:default
    fun homeZone():java.time.ZoneId=java.time.ZoneId.of(setting("homeTimezone","Africa/Cairo"))
    fun fxSnapshots()=docs("fx").mapNotNull { runCatching { JsonCodec.readFx(JSONObject(it.payload)) }.getOrNull() }
    fun latestFx()=fxSnapshots().maxWithOrNull(compareBy<FxSnapshot> { it.effectiveAt }.thenBy { it.fetchedAt })
    fun fxAt(at:Instant)=fxSnapshots().filter { it.effectiveAt<=at&&!it.refreshDueAt(at) }.maxWithOrNull(compareBy<FxSnapshot> { it.effectiveAt }.thenBy { it.fetchedAt })
    fun tags(id:String):List<String> = documentsById["entrymeta:$id"]?.let { row->val a=JSONObject(row.payload).getJSONArray("tags");(0 until a.length()).map(a::getString) }?:emptyList()
    fun balance(id:String):Long {
        val exact=balancesByAccount[id]?:BigInteger.ZERO
        if(exact.bitLength()>63)throw ArithmeticException("Balance exceeds supported integer range")
        return exact.toLong()
    }
    private val localGold by lazy(LazyThreadSafetyMode.PUBLICATION) {
        documentsById["setting:goldQuote"]?.payload?.let(::decodeGoldQuote)
    }
    fun goldQuote(): GoldQuote? = localGold
    fun goldName(header:ManualAssetHeader):String {
        val grams=GoldWeight.grams(header) ?: return header.name
        return GoldWeight.name(grams, goldKarat(header) ?: return header.name)
    }
    fun goldAccountName(id:String):String? {
        if (!id.startsWith("managed:wealth:")) return null
        val row=documentsById["manualAsset:" + id.removePrefix("managed:wealth:")] ?: return null
        val header=ManualAssets.header(row)
        return if (header.kind==ManualAssetKind.GOLD) goldName(header) else null
    }
    fun goldKarat(header:ManualAssetHeader):Int?=setting("goldKarat:${header.id}","").toIntOrNull()?.takeIf { it in 1..24 } ?: GoldWeight.karat(header) ?: 24.takeIf { GoldWeight.grams(header)!=null }
    fun goldValue(header:ManualAssetHeader):Long? {
        val quote=goldQuote()?:return null
        val grams=GoldWeight.grams(header)?:return null
        val karat=goldKarat(header)?:return null
        val fx=if(header.currency==Currency.EGP) null else latestFx() ?: return null
        return runCatching { quote.valueMinor(grams,karat,header.currency,fx) }.getOrNull()
    }
    private val liveGold by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val grouped=docs("manualAssetEvent").map(ManualAssets::event).groupBy { it.assetId }
        docs("manualAsset").map(ManualAssets::header).filter { it.kind==ManualAssetKind.GOLD }.mapNotNull { header ->
            val events=grouped[header.id]?:return@mapNotNull null
            if(AssetLedger.replay(header,events).disposed)return@mapNotNull null
            goldValue(header)?.let { AssetLedger.account(header).id to it }
        }.toMap()
    }
    fun wealthBalance(id:String):Long=liveGold[id]?:balance(id)
    fun currentValuation(target:Currency)=Valuator.total(accounts.filter { it.type in listOf("ASSET","LIABILITY") }.map { Money(wealthBalance(it.id),Currency.valueOf(it.currency)) },target,latestFx())
    fun categoryRows():List<Category> = docs("category").map { val j=JSONObject(it.payload);Category(it.id,j.getString("en"),j.getString("ar"),j.getString("icon"),j.getString("accent"),(0 until j.getJSONArray("aliases").length()).map { n->j.getJSONArray("aliases").getString(n) },j.optional("parent"),j.optString("notes"),if(j.has("archivedAt")&&!j.isNull("archivedAt"))j.getLong("archivedAt")else null,j.optInt("revision",1)) }
}
class VaultRepository(val db:VaultDatabase,private val onFinancialChange:(()->Unit)?=null) {
    init {
        if(onFinancialChange!=null)db.invalidationTracker.addObserver(object:androidx.room.InvalidationTracker.Observer("accounts","entries","postings") {
            override fun onInvalidated(tables:Set<String>) { onFinancialChange.invoke() }
        })
    }
    internal fun recheckFunding() { onFinancialChange?.invoke() }
    val dao=db.dao()
    private data class ObservedJournal(val epoch:String?,val position:JournalPosition,val entries:List<JournalEntry>)
    private val entries=flow {
        var previous:ObservedJournal?=null
        db.invalidationTracker.createFlow("entries","postings").collect { invalidated->
            val current=db.withTransaction { readObservedJournal(previous,invalidated) }
            previous=current
            emit(current.entries)
        }
    }.flowOn(Dispatchers.Default)
    val state=combine(dao.observeAccounts(),entries,dao.observeDocuments(),::VaultState)

    private suspend fun readObservedJournal(previous:ObservedJournal?,invalidated:Set<String>):ObservedJournal {
        val epoch=dao.document("device:restoreEpoch")?.payload
        val position=dao.journalPosition()
        // Journal rows are append-only. Restore replaces the rows and epoch in the same transaction.
        if(previous!=null&&epoch==previous.epoch) {
            if(position==previous.position&&"postings" !in invalidated)return previous
            val last=previous.position.lastRowId
            val growth=position.entryCount-previous.position.entryCount
            if(last!=null&&growth in 1..4096&&position.lastRowId?.let { it>last }==true) {
                val additions=dao.entriesAfter(last)
                if(additions.size.toLong()==growth) {
                    // New rows precede older rows with the same timestamp, as in the full query.
                    val combined=(additions.map { it.domain() }+previous.entries).sortedByDescending { it.occurredAt }
                    return ObservedJournal(epoch,position,combined)
                }
            }
        }
        return ObservedJournal(epoch,position,readEntries())
    }

    internal suspend fun readEntries():List<JournalEntry> {
        // Keep each SQLCipher result in a small cursor window. Both scans share the caller's transaction.
        val postings=HashMap<String,MutableList<PostingRow>>()
        var from=Long.MIN_VALUE
        while(true) {
            val page=dao.postingPage(from)
            if(page.isEmpty())break
            for(row in page)postings.getOrPut(row.posting.entryId) { ArrayList(2) }.add(row.posting)
            val last=page.last().position
            if(last==Long.MAX_VALUE)break
            from=last+1
        }
        val entries=ArrayList<JournalEntry>()
        from=Long.MIN_VALUE
        while(true) {
            val page=dao.entryPage(from)
            if(page.isEmpty())break
            for(row in page)entries.add(EntryWithPostings(row.entry,postings.remove(row.entry.id).orEmpty()).domain())
            val last=page.last().position
            if(last==Long.MAX_VALUE)break
            from=last+1
        }
        entries.reverse()
        entries.sortByDescending { it.occurredAt }
        return entries
    }

    internal suspend fun exactBalance(account:String,through:Instant?=null):BigInteger {
        val radix=BigInteger.valueOf(1_000_000_000)
        val chunks=if(through==null)dao.balanceChunks(account) else dao.datedBalanceChunks(account,through.toEpochMilli())
        return chunks.fold(BigInteger.ZERO) { total, chunk ->
            total + BigInteger.valueOf(chunk.whole) * radix + BigInteger.valueOf(chunk.remainder)
        }
    }

    suspend fun snapshot()=db.withTransaction { VaultState(dao.accounts(),readEntries(),dao.documents()) }
    suspend fun metadata(kinds:List<String>)=db.withTransaction { VaultState(dao.accounts(),emptyList(),dao.documentsOfKinds(kinds)) }
    suspend fun setting(id:String,value:String) {
        if(id in setOf("homeTimezone","backupZone"))java.time.ZoneId.of(value)
        require(id!="hideAmounts"||value in listOf("true","false"))
        LedgerPreferences.validate(id,value)
        dao.document(DocumentRow("setting:$id","setting",value))
    }
    suspend fun possiblePayments(account:String,amount:Money,kind:EntryKind,at:Instant)=RecordMatcher.possible(dao.activePayments(account,kind.name,at.minusSeconds(86400).toEpochMilli(),at.plusSeconds(86400).toEpochMilli()).map { it.domain() },account,amount,kind,at)
    suspend fun seed()=db.withTransaction {
        if(dao.document("setting:initialized")!=null)return@withTransaction
        for(c in Currency.entries) {
            dao.account(AccountRow(Ledger.clearingId(c),"FX clearing",c.name,"CLEARING"))
            dao.account(AccountRow("equity:$c","Opening equity",c.name,"EQUITY"))
            dao.account(AccountRow("income:$c","Income",c.name,"INCOME"))
        }
        val list=listOf(
            Category("food","Food & dining","الطعام والمطاعم","🍽","#D9B76A",listOf("coffee","dinner","lunch","restaurant","مطعم","قهوة","غداء","عشاء")),
            Category("groceries","Groceries","البقالة","🛒","#66D0AE",listOf("supermarket","groceries","carrefour","بقالة","سوبر ماركت","كارفور")),
            Category("transport","Transport","المواصلات","🚗","#8DB7F2",listOf("taxi","uber","fuel","transport","تاكسي","اوبر","بنزين","مواصلات")),
            Category("utilities","Bills & utilities","الفواتير والخدمات","⚡","#E7A36D",listOf("electricity","internet","water bill","كهرباء","انترنت","إنترنت","فاتورة")),
            Category("health","Health","الصحة","♥","#E69BB5",listOf("pharmacy","doctor","clinic","صيدلية","دكتور","عيادة")),
            Category("housing","Housing & mortgage","السكن والقسط العقاري","⌂","#D9B76A",listOf("mortgage","rent","قسط","ايجار","إيجار")),
            Category("subscriptions","Subscriptions","الاشتراكات","↻","#BAA1E4",listOf("subscription","netflix","اشتراك")),
            Category("interest","Interest & fees","الفوائد والرسوم","%","#E7A36D",listOf("interest","fee","فوائد","رسوم"))
        )
        for(cat in list)saveCategoryInside(cat)
        dao.document(DocumentRow("setting:initialized","setting","true"))
    }
    private suspend fun saveCategoryInside(c:Category) {
        val normalized=c.copy(arabic=c.arabic.ifBlank { c.english })
        CategoryRules.validate(normalized,metadata(listOf("category")).categoryRows())
        if(c.icon.startsWith("asset:"))require(dao.document(c.icon)?.kind=="categoryasset") { "Personal icon is missing" }
        dao.document(DocumentRow(c.id,"category",JSONObject().put("en",c.english).put("ar",c.arabic.ifBlank { c.english }).put("icon",c.icon).put("accent",c.accent).put("aliases",JSONArray(c.aliases)).put("parent",c.parentId).put("notes",c.notes).put("archivedAt",c.archivedAt).put("revision",c.revision).toString()))
        val accounts=dao.accounts().associateBy { it.id }
        for(cur in Currency.entries) {
            val account=accounts["${c.id}:$cur"]
            require(account==null||account.type=="EXPENSE"&&account.currency==cur.name) { "Category identity conflicts with existing data" }
            if(account==null)dao.account(AccountRow("${c.id}:$cur",c.english,cur.name,"EXPENSE"))
        }
    }
    suspend fun saveCategory(c:Category,asset:DocumentRow?=null)=db.withTransaction {
        if(asset!=null){require(asset.id==c.icon) { "Personal icon is missing" };CategoryAssets.validate(asset);require(dao.document(asset.id)?.kind in listOf(null,"categoryasset")) { "Category identity conflicts with existing data" };dao.document(asset)}
        val old=dao.document(c.id)
        require(old==null||old.kind=="category") { "Category identity conflicts with existing data" }
        if(old!=null){val previous=JSONObject(old.payload);val revision=previous.optInt("revision",1);val history="categoryRevision:${c.id}:$revision";require(dao.document(history)==null) { "Category identity conflicts with existing data" };dao.document(DocumentRow(history,"categoryRevision",old.payload));saveCategoryInside(c.copy(revision=Math.incrementExact(revision)))}else saveCategoryInside(c)
    }
    suspend fun archiveCategory(id:String,archived:Boolean)=db.withTransaction {
        val s=metadata(listOf("category","recurring"));val category=s.categoryRows().first { it.id==id }
        require(!archived||s.docs("recurring").none { JSONObject(it.payload).getString("category")==id&&JSONObject(it.payload).optBoolean("active",true) }) { "Pause recurring expenses before archiving their category" }
        saveCategory(category.copy(archivedAt=if(archived)System.currentTimeMillis()else null))
    }
    suspend fun createAccount(name:String,currency:Currency,type:AccountType,opening:Long,method:PaymentMethod?,suffix:String?,id:String=UUID.randomUUID().toString())=ledgerTransaction {
        require(name.isNotBlank()&&name.length<=80) { "Use an account name from 1 to 80 characters." }
        require(id.isNotBlank()&&type in Ledger.userTypes&&!Ledger.isManagedAccountId(id)&&!ManualAssets.ownsAccount(id))
        val cleanSuffix=suffix?.let(Digits::normalize)?.trim()?.ifBlank { null }
        require(cleanSuffix==null||Regex("\\d{4}").matches(cleanSuffix)) { "Use only the last four card digits." }
        val row=AccountRow(id,name.trim(),currency.name,type.name)
        method?.let { Instrument(id,it,cleanSuffix).validate(row.domain()) }
        dao.accounts().firstOrNull { it.id==id }?.let { existing->
            val initial=dao.entryWithPostingsByKey("opening:$id")
            val sameOpening=if(opening==0L)initial==null else initial?.entry?.kind==EntryKind.OPENING.name&&initial.postings.singleOrNull { it.accountId==id }?.signedMinor==opening
            val instrument=dao.document("instrument:$id")?.let { JSONObject(it.payload) }
            val sameInstrument=if(method==null)instrument==null else instrument!=null&&instrument.optString("account")==id&&instrument.optString("method")==method.name&&instrument.optional("suffix")?.let(Digits::normalize)?.ifBlank { null }==cleanSuffix
            require(existing.copy(archived=false)==row&&sameOpening&&sameInstrument) { "This account was already saved with different details. Open it from Accounts." }
            return@ledgerTransaction
        }
        dao.account(row)
        if(method!=null)saveInstrument("instrument:$id",Instrument(id,method,cleanSuffix))
        if(opening!=0L) {
            val at=Instant.now();val e=JournalEntry(UUID.randomUUID().toString(),"opening:$id",EntryKind.OPENING,at,"Opening balance",listOf(Posting(id,opening,currency),Posting("equity:$currency",Math.negateExact(opening),currency)))
            postInside(e)
        }
    }
    suspend fun saveInstrument(id:String,instrument:Instrument)=db.withTransaction {
        require(id.startsWith("instrument:")&&id.length>"instrument:".length)
        val existing=dao.document(id)
        require(existing==null||existing.kind=="instrument"&&JSONObject(existing.payload).getString("account")==instrument.accountId)
        val account=requireNotNull(dao.accounts().firstOrNull { it.id==instrument.accountId })
        require(Ledger.isFundingAccount(account.domain())) { "Choose an active payment account." }
        val saved=instrument.copy(suffix=instrument.suffix?.let(Digits::normalize)?.trim()?.ifBlank { null },aliases=instrument.aliases.map(String::trim).filter(String::isNotBlank).distinct())
        saved.validate(account.domain())
        val payload=JSONObject().put("account",saved.accountId).put("method",saved.method.name).put("suffix",saved.suffix).put("aliases",JSONArray(saved.aliases)).toString()
        if(existing?.payload!=payload)dao.document(DocumentRow(id,"instrument",payload))
    }
    private suspend fun postInside(entry:JournalEntry,managed:Boolean=false) {
        if(!managed)require(!entry.idempotencyKey.startsWith("manual-asset:")&&
            entry.postings.none { Ledger.isManagedAccountId(it.accountId)||ManualAssets.ownsAccount(it.accountId) }&&
            entry.reversesId?.let { dao.entryById(it)?.idempotencyKey?.startsWith("manual-asset:") }!=true) {
            "Use the holding's original correction workflow."
        }
        if(!managed) {
            require(!Reimbursements.ownsJournal(entry.idempotencyKey))
            if(entry.reversesId!=null&&dao.documentsOfKinds(listOf("reimbursement")).isNotEmpty()) {
                require(ReimbursementLinks.active(snapshot()).none { it.source==entry.reversesId }) {
                    "Undo the reimbursement link before correcting this record."
                }
            }
        }
        if(dao.countKey(entry.idempotencyKey)>0)return
        entry.validate(dao.accounts().map { it.domain() }.associateBy { it.id })
        requireNotNull(currentCoroutineContext()[LedgerWrite]).accounts.addAll(entry.postings.map { it.accountId })
        dao.entry(entry.toEntryRow())
        dao.postings(entry.toPostingRows())
    }
    suspend fun post(entry:JournalEntry)=ledgerTransaction { postInside(entry) }

    internal suspend fun postImportedPayments(entries:List<JournalEntry>,accounts:Map<String,Account>) {
        val execution=currentCoroutineContext()
        val write=checkNotNull(execution[LedgerWrite]).also { check(it.database===db) }
        for(batch in entries.chunked(512)) {
            execution.ensureActive()
            batch.forEach { entry->
                require(entry.idempotencyKey.startsWith("csv:")&&entry.reversesId==null&&
                    entry.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)&&
                    entry.postings.none { Ledger.isManagedAccountId(it.accountId)||ManualAssets.ownsAccount(it.accountId) })
                entry.validate(accounts)
                entry.postings.forEach { write.accounts+=it.accountId }
            }
            dao.insertEntries(batch.map { it.toEntryRow() })
            dao.postings(batch.flatMap { it.toPostingRows() })
        }
    }

    internal suspend fun postManagedReimbursement(entry:JournalEntry) {
        require(Reimbursements.ownsJournal(entry.idempotencyKey)&&entry.postings.any { Reimbursements.ownsAccount(it.accountId) })
        postInside(entry,managed=true)
    }

    suspend fun applyManualAsset(header:ManualAssetHeader,request:ManualAssetRequest):ManualAssetChange=ledgerTransaction {
        val normalized=AssetLedger.normalize(header)
        val before=snapshot()
        ManualAssets.validate(before)
        val stored=before.docs("manualAsset").singleOrNull { it.id=="manualAsset:${normalized.id}" }
        if(stored==null) {
            require(request.action is ManualAssetAction.Create&&request.expectedRevision==0)
            val holding=AssetLedger.account(normalized)
            dao.account(AccountRow(holding.id,holding.name,holding.currency.name,holding.type.name))
            val equity=AssetLedger.equity(normalized.currency)
            if(before.accounts.none { it.id==equity.id })dao.account(AccountRow(equity.id,equity.name,equity.currency.name,equity.type.name))
        }else require(ManualAssets.header(stored)==normalized) { "Holding details have changed." }
        require(request.evidenceId?.let { id->before.docs("source").any { it.id==id } }!=false)
        val history=before.docs("manualAssetEvent").map(ManualAssets::event).filter { it.assetId==normalized.id }
        val change=AssetLedger.prepare(normalized,history,request,dao.accounts().map { it.domain() },before.entries)
        if(change.replayed)return@ledgerTransaction change
        val eventRow=ManualAssets.eventRow(change.event)
        require(dao.document(eventRow.id)==null) { "Holding event identity is already in use." }
        if(stored==null) {
            val headerRow=ManualAssets.headerRow(normalized,request.recordedAt)
            require(dao.document(headerRow.id)==null)
            dao.document(headerRow)
        }
        dao.document(eventRow)
        change.journal?.let { postInside(it,managed=true) }
        ManualAssets.validate(snapshot())
        change
    }
    suspend fun deleteHoldingEvent(assetId:String,revision:Int,expectedRevision:Int)=ledgerTransaction {
        val before=snapshot()
        ManualAssets.validate(before)
        val header=ManualAssets.header(before.docs("manualAsset").single { it.id=="manualAsset:$assetId" })
        val old=before.docs("manualAssetEvent").map(ManualAssets::event).filter { it.assetId==assetId }
        require(old.size==expectedRevision) { "The holding changed; review it again" }
        val revised=AssetLedger.withoutEvent(header,old,revision)
        val oldJournalIds=old.mapNotNull { it.journalId }.toSet()
        val newJournals=revised.mapNotNull { it.journal }
        val newIds=newJournals.map { it.id }.toSet()
        val removed=oldJournalIds-newIds
        val assetAccount=AssetLedger.account(header).id
        val otherEntries=before.entries.filterNot { it.id in oldJournalIds }
        // Do not orphan external journal references or reviewed receipts.
        require(otherEntries.none { it.reversesId in oldJournalIds })
        val otherDocs=before.documents.filterNot { it.kind in setOf("manualAsset","manualAssetEvent") && (it.id=="manualAsset:$assetId" || old.any { event->it.id=="manualAssetEvent:${event.request.eventId}" }) }
        require(otherDocs.none { it.kind !in setOf("entrymeta","manualAssetEvent","accountOrganization") && (removed.any { id->it.payload.contains(id) } || revised.isEmpty() && it.payload.contains(assetAccount)) }) { "This holding is referenced by another record." }
        val headers=before.docs("manualAsset").map(ManualAssets::header).filterNot { revised.isEmpty()&&it.id==assetId }
        val otherEvents=before.docs("manualAssetEvent").map(ManualAssets::event).filter { it.assetId!=assetId }
        val equity=AssetLedger.equity(header.currency).id
        val removeEquity=revised.isEmpty()&&headers.none { it.currency==header.currency }
        val accounts=before.accounts.filterNot { revised.isEmpty()&&(it.id==assetAccount||removeEquity&&it.id==equity) }
        val entries=otherEntries+newJournals
        AssetLedger.validate(headers,otherEvents+revised.map { it.event },accounts.map { it.domain() },entries)
        if(revised.isEmpty())AccountOrganizationStore.update(this) { it.copy(assignments=it.assignments-assetAccount) }
        oldJournalIds.forEach { id->dao.deleteEntry(id);if(id in removed)dao.deleteDocument("entrymeta:$id") }
        old.forEach { dao.deleteDocument("manualAssetEvent:${it.request.eventId}") }
        if(revised.isEmpty()) {
            dao.deleteDocument("manualAsset:$assetId")
            dao.deleteDocument("setting:goldKarat:$assetId")
            dao.deleteAccount(assetAccount)
            if(removeEquity)dao.deleteAccount(equity)
        }
        revised.forEach { change->dao.document(ManualAssets.eventRow(change.event));change.journal?.let { j->dao.entry(j.toEntryRow());dao.postings(j.toPostingRows()) } }
        val after=snapshot()
        ManualAssets.validate(after)
        AccountOrganizationStore.validate(after)
        ReimbursementLinks.validate(after)
        com.saldovault.app.integration.CardStatements.validate(after)
        entries.flatMap { it.postings.map { p->p.accountId } }.distinct().forEach { require(exactBalance(it).bitLength()<=63) }
        // Invalidate the append-only journal reader and any stale backup review.
        dao.document(DocumentRow("device:restoreEpoch","device",UUID.randomUUID().toString()))
    }
    suspend fun split(accountId:String,parts:List<Pair<String,Long>>,note:String,at:Instant,key:String)=ledgerTransaction {
        val s=metadata(listOf("fx","category"));val account=s.accounts.first { it.id==accountId }.domain()
        require(parts.all { part->s.categoryRows().any { it.id==part.first&&it.archivedAt==null } }) { "Choose an active category" }
        val categories=parts.map { (id,n)->s.accounts.first { it.id=="$id:${account.currency}" }.domain() to Money(n,account.currency) }
        val fx=s.fxAt(at)
        postInside(Ledger.splitPayment(UUID.randomUUID().toString(),key,account,categories,at,note,fx?.id))
    }
    suspend fun reconcile(accountId:String,actual:Long,reason:String)=ledgerTransaction {
        require(reason.isNotBlank()){"A statement reference or reason is required"}
        val accounts=dao.accounts();val a=accounts.first { it.id==accountId }.domain();val equity=accounts.first { it.id=="equity:${a.currency}" }.domain()
        val balance=exactBalance(accountId)
        require(balance.bitLength()<=63) { "Balance exceeds supported integer range" }
        Ledger.reconcile(UUID.randomUUID().toString(),UUID.randomUUID().toString(),a,equity,balance.toLong(),Money(actual,a.currency),Instant.now(),reason)?.let { postInside(it) }
    }
    suspend fun reverse(entryId:String,reason:String)=ledgerTransaction {
        require(reason.isNotBlank())
        val s=snapshot();val e=s.entries.first { it.id==entryId }
        require(e.kind!=EntryKind.REVERSAL && s.entries.none { it.reversesId==entryId }){"This record has already been reversed"}
        require(s.docs("occurrence").none { e.idempotencyKey.startsWith(it.id+":") }){"Correct the actual installment allocation before reversing this payment"}
        postInside(e.reversal("reverse:$entryId",e.occurredAt).copy(note="Reversed: $reason"))
    }
    suspend fun renameAccount(id:String,name:String)=db.withTransaction {
        require(name.isNotBlank()&&name.length<=80) { "Use an account name from 1 to 80 characters." }
        val a=dao.accounts().first { it.id==id };require(a.type in listOf("ASSET","LIABILITY")&&!Ledger.isManagedAccountId(id))
        dao.updateAccount(a.copy(name=name.trim()))
    }
    suspend fun archiveAccount(id:String,archived:Boolean)=db.withTransaction {
        val a=dao.accounts().first { it.id==id };require(a.type in listOf("ASSET","LIABILITY")&&!Ledger.isManagedAccountId(id))
        require(!archived||dao.documentsOfKinds(listOf("recurring")).none { JSONObject(it.payload).getString("account")==id&&JSONObject(it.payload).optBoolean("active",true) }){"Pause recurring expenses before archiving their account"}
        dao.updateAccount(a.copy(archived=archived))
    }
    suspend fun postPayment(accountId:String,categoryId:String,amount:Long,kind:EntryKind,note:String,at:Instant,key:String=UUID.randomUUID().toString(),evidence:String?=null,tags:List<String> = emptyList()) =ledgerTransaction {
        if(dao.countKey(key)>0)return@ledgerTransaction
        val state=metadata(listOf("fx","category","incomeCategory"));if(kind==EntryKind.EXPENSE)require(state.categoryRows().any { it.id==categoryId&&it.archivedAt==null }) { "Choose an active category" };val a=state.accounts.first { it.id==accountId }.domain();val id=if(kind==EntryKind.INCOME)IncomeCategories.counterpart(state,categoryId,a.currency) else "$categoryId:${a.currency}"
        val category=state.accounts.first { it.id==id }.domain()
        val quote=state.fxAt(at)
        postInside(Ledger.payment(UUID.randomUUID().toString(),key,a,category,Money(amount,a.currency),kind,note,at,quote?.id,evidence))
        if(tags.isNotEmpty())setEntryTags(requireNotNull(dao.entryByKey(key)).id,tags)
    }
    suspend fun saveFx(f:FxSnapshot)=db.withTransaction {
        val limit=Instant.now().plusSeconds(300)
        require(f.effectiveAt<=limit&&f.fetchedAt<=limit) { "Future FX snapshot rejected" }
        val latest=metadata(listOf("fx")).latestFx()
        require(f.acceptsAfter(latest)) { "Older FX snapshot rejected" }
        if(latest!=null&&f.effectiveAt==latest.effectiveAt&&f.fetchedAt.toEpochMilli()<=latest.fetchedAt.toEpochMilli()) {
            require(f.provider==latest.provider&&f.perUsd==latest.perUsd&&f.nextUpdateAt==latest.nextUpdateAt) { "Older FX observation rejected" }
            return@withTransaction
        }
        val previous=dao.document(f.id)?.let { JsonCodec.readFx(JSONObject(it.payload)) }
        // Providers can revise the same effective timestamp. Never rewrite a rate used by history.
        val stored=if(previous!=null)f.copy(id=f.id+":revision:${f.effectiveAt.toEpochMilli()}:${f.fetchedAt.toEpochMilli()}:"+FinancialParser.fingerprint(f.perUsd.entries.sortedBy { it.key.name }.joinToString { "${it.key}:${it.value.toPlainString()}" }).take(16))else f
        val existing=dao.document(stored.id)
        if(existing==null)dao.document(DocumentRow(stored.id,"fx",JsonCodec.fx(stored).toString()))
    }.also { recheckFunding() }
    suspend fun restoreEpoch():String=db.withTransaction {
        dao.document("device:restoreEpoch")?.payload?:UUID.randomUUID().toString().also { dao.document(DocumentRow("device:restoreEpoch","device",it)) }
    }
    suspend fun exportJson():ByteArray=db.withTransaction { val s=snapshot();JSONObject().put("schema",when {
        s.documents.any(ReimbursementLinks::owns)->3
        s.documents.any(ManualAssets::ownsDocument)->2
        else->1
    }).put("package","com.saldovault.app").put("created",System.currentTimeMillis()).put("audioIncluded",false)
        .put("accounts",JSONArray(s.accounts.map { JSONObject().put("id",it.id).put("name",it.name).put("currency",it.currency).put("type",it.type).put("archived",it.archived) }))
        .put("entries",JSONArray(s.entries.map(JsonCodec::entry)))
        .put("documents",JSONArray(s.documents.filter { it.kind!="voicechunk"&&it.kind!="device"&& !it.id.startsWith("device:") }.map { row->val payload=if(row.kind=="voice")JSONObject(row.payload).put("status","restored").put("audioIncluded",false).toString()else row.payload;JSONObject().put("id",row.id).put("kind",row.kind).put("payload",payload).put("updatedAt",row.updatedAt) })).toString().toByteArray() }
    suspend fun restoreJson(bytes:ByteArray,expectedFingerprint:String?=null,checkActive:(()->Unit)?=null)=db.withTransaction {
        val ensureActive=checkActive?:currentCoroutineContext()::ensureActive
        ensureActive()
        if(expectedFingerprint!=null)require(fingerprint()==expectedFingerprint) { "Your records changed while the backup was being checked. Nothing was replaced. Retry restore." }
        val j=JSONObject(String(bytes,Charsets.UTF_8))
        val schema=j.strictLong("schema")
        require(schema in 1L..3L&&j.strictString("package")=="com.saldovault.app")
        val accounts=j.getJSONArray("accounts").objects().map { AccountRow(it.strictString("id"),it.strictString("name"),Currency.valueOf(it.strictString("currency")).name,AccountType.valueOf(it.strictString("type")).name,it.get("archived") as Boolean) }
        val entries=j.getJSONArray("entries").objects().map(JsonCodec::readEntry)
        val entryIds=entries.mapTo(mutableSetOf()) { it.id }
        require(accounts.map { it.id }.distinct().size==accounts.size&&entries.map { it.idempotencyKey }.distinct().size==entries.size&&entryIds.size==entries.size)
        val map=accounts.associate { it.id to it.domain() }
        val historicalAccounts=map.mapValues { (_,a)->a.copy(archived=false) }
        val balances=mutableMapOf<String,BigInteger>()
        entries.forEach { e->
            ensureActive()
            e.validate(historicalAccounts)
            e.postings.forEach { p->balances[p.accountId]=(balances[p.accountId]?:BigInteger.ZERO)+BigInteger.valueOf(p.signedMinor) }
        }
        require(balances.values.all { it.bitLength()<=63 }) { "Balance exceeds supported integer range" }
        val docs=j.getJSONArray("documents").objects().map { DocumentRow(it.strictString("id"),it.strictString("kind"),it.strictString("payload"),it.strictLong("updatedAt")) }
        val docsById=docs.associateBy { it.id }
        require(docsById.size==docs.size&&docs.none { it.kind=="device"||it.id.startsWith("device:") })
        val restored=VaultState(accounts,entries,docs)
        val fxIds=restored.fxSnapshots().map { it.id }.toSet()
        require(restored.docs("fx").all { it.id==JsonCodec.readFx(JSONObject(it.payload)).id })
        require(entries.all { it.fxSnapshotId==null||it.fxSnapshotId in fxIds }){"Backup references missing exchange rates"}
        val categories=restored.categoryRows();CategoryRules.validateAll(categories)
        docs.filter { it.kind=="categoryasset" }.forEach { CategoryAssets.validate(it) }
        val assetIds=docs.filter { it.kind=="categoryasset" }.map { it.id }.toSet()
        val categoryIds=categories.onEach { c->
            if(c.icon.startsWith("asset:"))require(c.icon in assetIds) { "Backup references a missing personal icon" }
            Currency.entries.forEach { cur->require(map["${c.id}:$cur"]?.let { it.type==AccountType.EXPENSE&&it.currency==cur }==true) }
        }.map { it.id }.toSet()
        require(restored.setting("currency","EGP") in Currency.entries.map { it.name }&&restored.setting("language","en") in listOf("en","ar")&&restored.setting("theme","dark") in listOf("dark","light","system"))
        restored.homeZone();java.time.ZoneId.of(restored.setting("backupZone","Africa/Cairo"))
        require(restored.setting("hideAmounts","false") in listOf("true","false"))
        docs.forEach { row->ensureActive();require(row.id.isNotBlank()&&row.kind.isNotBlank());when(row.kind){
            "fx"->JsonCodec.readFx(JSONObject(row.payload))
            "instrument"->{val instrument=JsonCodec.readInstrument(JSONObject(row.payload));instrument.validate(requireNotNull(map[instrument.accountId]))}
            "recurring"->{val p=JSONObject(row.payload);val a=requireNotNull(map[p.getString("account")]);require(a.currency.name==p.getString("currency")&&p.getLong("minor")>0&&p.getString("category") in categoryIds);com.saldovault.app.integration.PlanCodec.recurrence(row.id,p).dateAt(0)}
            "occurrence"->{val p=JSONObject(row.payload);val a=requireNotNull(map[p.getString("account")]);require(a.currency.name==p.getString("currency")&&p.getString("category") in categoryIds);com.saldovault.app.integration.PlanCodec.installment(row.id,p).remaining()}
            "budgets","goals"->{val p=JSONObject(row.payload);Currency.valueOf(p.getString("currency"));require(p.getLong("target")>0&&p.getString("name").isNotBlank());p.optional("account")?.let { account->require(map[account]?.type in Ledger.userTypes);if(row.kind=="goals")require(map[account]?.currency?.name==p.getString("currency")&&map[account]?.type==AccountType.ASSET) };p.optional("category")?.let { require(it in categoryIds) };if(row.kind=="goals")require(p.optLong("allocated",0) in 0..p.getLong("target"))}
            "captureLink"->{
                val p=JSONObject(row.payload)
                require(p.getString("entry") in entryIds&&docsById[p.getString("evidence")]?.kind=="source")
                p.optional("candidate")?.let { candidate->
                    require(row.id=="capture-link:$candidate")
                    docsById["capture-learning:$candidate"]?.let { learning->
                        require(learning.kind=="captureLearning")
                        val l=JSONObject(learning.payload);require(l.getString("entry")==p.getString("entry")&&l.getString("evidence")==p.getString("evidence")&&l.optBoolean("voided")==p.optBoolean("voided"))
                    }
                }
                if(p.has("voided")){require(p.get("voided") is Boolean);if(p.getBoolean("voided"))require(p.getLong("voidedAt")>=0)}
                if(p.has("review")) {
                    val r=p.getJSONObject("review");val a=requireNotNull(map[r.getString("account")])
                    require(p.getString("candidate").isNotBlank()&&a.currency.name==r.getString("currency")&&r.getLong("minor")>0&&r.getString("kind") in listOf("EXPENSE","INCOME","REFUND")&&!r.has("text"))
                    r.getLong("occurredAt");if(r.getString("kind")=="EXPENSE")require(r.getString("category") in categoryIds)
                }
            }
            "captureLearning"->{
                val p=JSONObject(row.payload)
                require(p.getString("entry") in entryIds&&p.getString("category") in categoryIds&&p.getString("phrase").isNotBlank()&&p.getString("phrase")==CategoryResolver.normalize(p.getString("phrase"))&&docsById[p.getString("evidence")]?.kind=="source"&&row.updatedAt>=0&&row.updatedAt<Long.MAX_VALUE-1)
                if(p.has("voided")){require(p.get("voided") is Boolean);if(p.getBoolean("voided"))require(p.getLong("voidedAt")>=0)}
            }
            "entrymeta"->{val p=JSONObject(row.payload);require(p.getString("entry") in entryIds);val a=p.getJSONArray("tags");EntryTags.validate((0 until a.length()).map(a::getString))}
            "correction"->{val p=JSONObject(row.payload);require(p.getString("original") in entryIds&&p.getString("corrected") in entryIds)}
            "voicechunk"->error("Device-specific audio paths are not a portable backup")
        } }
        require(schema>=2L||docs.none(ManualAssets::ownsDocument)) { "This backup requires the holdings format." }
        require(schema>=3L||docs.none(ReimbursementLinks::owns)) { "This backup requires the reimbursements format." }
        IncomeCategories.validate(restored)
        AccountOrganizationStore.validate(restored)
        LedgerPreferences.validate(restored)
        ManualAssets.validate(restored)
        ManualAssets.validateFunding(restored)
        ReimbursementLinks.validate(restored)
        restored.docs("splitTemplate").forEach { SplitTemplates.validate(restored,SplitTemplates.read(it)) }
        com.saldovault.app.integration.CardStatements.validate(restored)
        restored.docs("budgets").forEach { com.saldovault.app.integration.BudgetPlans.validate(it) }
        ensureActive()
        dao.clearPostings();dao.clearEntries();dao.clearAccounts();dao.clearDocuments()
        dao.insertAccounts(accounts)
        // Validate archived historical entries without altering the restored account archive state.
        entries.chunked(512).forEach { batch->
            ensureActive()
            dao.insertEntries(batch.map { it.toEntryRow() })
            dao.postings(batch.flatMap { it.toPostingRows() })
        }
        docs.chunked(512).forEach { batch->ensureActive();dao.insertDocuments(batch) }
        dao.document(DocumentRow("device:restoreEpoch","device",UUID.randomUUID().toString()))
        ensureActive()
    }
}

internal fun JournalEntry.toEntryRow()=EntryRow(id,idempotencyKey,kind.name,occurredAt.toEpochMilli(),note,fxSnapshotId,evidenceId,reversesId)
internal fun JournalEntry.toPostingRows()=postings.mapIndexed { index,p->PostingRow("$id:$index",id,p.accountId,p.signedMinor,p.currency.name,p.categoryId) }
