package com.saldovault.app.integration

import java.util.UUID
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import com.saldovault.app.VaultApp
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

class CaptureService(private val repo:VaultRepository) {
    suspend fun approveTemplate(sender:String,text:String,account:String,currency:Currency,kind:EntryKind,category:String) {
        val paymentAccount=repo.dao.accounts().firstOrNull { it.id==account }?.domain()
        require(paymentAccount!=null&&Ledger.isFundingAccount(paymentAccount)&&paymentAccount.currency==currency)
        require(kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))
        val signature=SmsTemplate.shape(text)
        repo.dao.document(DocumentRow("sms-template:"+FinancialParser.fingerprint("$sender:$signature"),"smsTemplate",JSONObject().put("sender",sender).put("signature",signature).put("account",account).put("currency",currency.name).put("kind",kind.name).put("category",category).put("enabled",true).toString()))
    }
    private fun template(row:DocumentRow):SmsTemplate? {
        val j=JSONObject(row.payload)
        if(!j.optBoolean("enabled"))return null
        return SmsTemplate(j.getString("sender"),j.getString("signature"),j.getString("account"),Currency.valueOf(j.getString("currency")),EntryKind.valueOf(j.getString("kind")),j.getString("category"))
    }
    suspend fun ingest(text:String,sourceId:String,sender:String?=null,replaceDraft:Boolean=false,provisional:Boolean=false,occurredAt:Instant=Instant.now()):Int =repo.ledgerTransaction {
        val evidenceId="source:"+FinancialParser.fingerprint(if(replaceDraft)sourceId else sourceId+":"+text)
        if(repo.dao.document(evidenceId)!=null&&(!replaceDraft||repo.dao.hasPostedEvidence(evidenceId)||repo.dao.documentsOfKinds(listOf("captureLink")).any { JSONObject(it.payload).getString("evidence")==evidenceId }))return@ledgerTransaction 0
        val s=repo.metadata(listOf("category","instrument","learned","captureLearning","sender","smsTemplate","setting"))
        if(sender!=null&&s.docs("sender").none { val j=JSONObject(it.payload);j.optString("sender")==sender&&j.optBoolean("enabled") })return@ledgerTransaction 0
        val instruments=s.docs("instrument").map { val j=JSONObject(it.payload);val account=j.getString("account");Instrument(account,PaymentMethod.valueOf(j.getString("method")),j.optional("suffix")?.let(Digits::normalize),listOfNotNull(s.accounts.firstOrNull { it.id==account }?.name)+(j.optJSONArray("aliases")?.let { a->(0 until a.length()).map { a.getString(it) } }?:emptyList())) }
        val learned=s.docs("learned").associate { val j=JSONObject(it.payload);j.getString("phrase") to j.getString("category") }.toMutableMap()
        val decisions=s.docs("captureLearning").sortedWith(compareBy<DocumentRow> { it.updatedAt }.thenBy { it.id })
            .map { JSONObject(it.payload) }.filterNot { it.optBoolean("voided") }
        val active=decisions.map { it.getString("entry") }.distinct().chunked(512)
            .flatMap { repo.dao.activeEntryIdsAmong(it) }.toHashSet()
        for(decision in decisions)if(decision.getString("entry") in active) {
            learned[decision.getString("phrase")]=decision.getString("category")
        }
        val indexId="source-index:"+FinancialParser.fingerprint("$sender:$text")
        val indexed=if(sender!=null)repo.dao.document(indexId)?.let { JSONObject(it.payload) }else null
        // Identical receipts can arrive late; keep them reviewable beyond the matching window.
        val possibleDuplicate=indexed!=null
        val zone=s.homeZone()
        val drafts=if(sender==null)DiaryCapture.parse(text,s.accounts.map { it.domain() },instruments,s.categoryRows(),learned)
            else FinancialParser.parse(text,s.accounts.map { it.domain() },instruments,s.categoryRows(),learned,splitClauses=false).map { DiaryDraft(it) }
        val voice = sender == null && sourceId.startsWith("voice:")
        val excerpts = if (voice) VoiceText.excerpts(text,drafts) else emptyList()
        val candidates=drafts.map { draft->
            val parsed=draft.payment
            val dateHint=CaptureDates.resolve(if(sender==null)parsed.text else text,occurredAt,zone)
            val whenPaid=dateHint.date?.takeIf { dateHint.issues.isEmpty() }?.let { CaptureDates.at(it,occurredAt,zone) }
            val eventAt=whenPaid?:occurredAt
            val c=parsed.copy(issues=parsed.issues+dateHint.issues)
            val account=c.accountId;val amount=c.amount;val kind=c.kind
            val ledgerMatch=account!=null&&amount!=null&&kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)&&repo.possiblePayments(account,amount,kind!!,eventAt).isNotEmpty()
            val candidate=if(possibleDuplicate||ledgerMatch)c.copy(issues=c.issues+"possible_duplicate")else c
            Triple(candidate,eventAt,draft)
        }
        run {
            if(repo.dao.document(evidenceId)!=null&&!replaceDraft)return@ledgerTransaction 0
            if(replaceDraft)repo.dao.documentsByPrefix("candidate","candidate:$evidenceId:%").forEach { repo.dao.deleteDocument(it.id) }
            repo.dao.document(DocumentRow(evidenceId,"source",JSONObject().put("text",text).put("sender",sender).put("sourceId",sourceId).put("seenAt",occurredAt.toEpochMilli()).toString()))
            if(sender!=null)repo.dao.document(DocumentRow(indexId,"sourceIndex",JSONObject().put("seenAt",occurredAt.toEpochMilli()).put("evidence",evidenceId).toString()))
            if (voice && !provisional) repo.rememberVoiceDrafts(sourceId,evidenceId,candidates.size)
            for((index,dated) in candidates.withIndex()) {
                val (c,eventAt,draft)=dated
                val key="candidate:$evidenceId:$index"
                val automatic=if(sender!=null&&!provisional)s.docs("smsTemplate").mapNotNull(::template).mapNotNull { it.trusted(c,sender) }.filter { it.kind==EntryKind.INCOME||s.categoryRows().any { category->category.id==it.categoryId&&category.archivedAt==null } }.distinctBy { listOf(it.accountId,it.categoryId,it.kind) }.singleOrNull()else null
                if(automatic!=null) {
                    repo.postPayment(automatic.accountId!!,automatic.categoryId!!,automatic.amount!!.minor,automatic.kind!!,automatic.text,eventAt,key,evidenceId)
                    repo.dao.document(DocumentRow("capture-result:$key","captureResult",JSONObject().put("evidence",evidenceId).put("status","automatically_posted").put("key",key).toString()))
                }else repo.dao.document(DocumentRow(key,"candidate",JSONObject().put("evidence",evidenceId).put("provisional",provisional).put("occurredAt",eventAt.toEpochMilli()).put("text",if(voice) excerpts[index] else c.text).put("minor",c.amount?.minor).put("rawAmount",c.rawAmount)
                    .put("currency",if(draft.spokenCurrency!=null)null else (c.amount?.currency?:c.currencyHint)?.name)
                    .put("kind",c.kind?.name).put("method",c.method?.name).put("account",c.accountId).put("category",c.categoryId)
                    .put("issues",JSONArray(c.issues.toList())).put("suggestedAccount",draft.accountSuggestion)
                    .put("suggestedCategory",draft.categorySuggestion).put("destinationAccount",draft.destinationAccount)
                    .put("suggestedDestination",draft.destinationSuggestion).put("receivedMinor",draft.received?.minor)
                    .put("receivedCurrency",draft.received?.currency?.name).put("unsupportedCurrency",draft.spokenCurrency).toString()))
            }
        }
        candidates.size
    }
    private suspend fun reviewable(candidateId:String,expectedPayload:String?=null,allowMissingEvidence:Boolean=false):JSONObject {
        val row=requireNotNull(repo.dao.document(candidateId)) { "This entry was already handled. Review the current list." }
        require(row.kind=="candidate")
        require(expectedPayload==null||row.payload==expectedPayload) { "This draft changed. Review the current details again." }
        val j=JSONObject(row.payload)
        require(!j.optBoolean("provisional",false)) { "Finish the recording before reviewing this entry." }
        val evidence=j.optional("evidence")
        require(if(evidence==null)allowMissingEvidence else repo.dao.document(evidence)?.kind=="source") { "Original source is unavailable." }
        return j
    }

    suspend fun ignore(candidateId: String, expectedPayload: String) = repo.ledgerTransaction {
        val draft = reviewable(candidateId, expectedPayload, allowMissingEvidence = true)
        repo.finishCandidate(candidateId, draft)
    }

    /** The user explicitly creates or selects a matching account while the draft remains intact. */
    suspend fun createDraftAccount(candidateId:String,id:String,name:String,currency:Currency,method:PaymentMethod,opening:Long,expectedPayload:String?=null):String=repo.ledgerTransaction {
        reviewable(candidateId,expectedPayload)
        val type=if(method==PaymentMethod.CREDIT)AccountType.LIABILITY else AccountType.ASSET
        val normalized=CategoryResolver.normalize(name)
        require(normalized.isNotBlank()) { "Use an account name from 1 to 80 characters." }
        val accounts=repo.dao.accounts().map { it.domain() }
        if(accounts.any { it.id==id }) {
            repo.createAccount(name,currency,type,opening,method,null,id)
            return@ledgerTransaction id
        }
        val matches=accounts.filter { it.type in Ledger.userTypes&&it.currency==currency&&CategoryResolver.normalize(it.name)==normalized }
        if(matches.isNotEmpty()) {
            val equivalent=matches.singleOrNull()?.takeIf { Ledger.isFundingAccount(it)&&it.type==type }
            val saved=equivalent?.let { repo.dao.document("instrument:"+it.id)?.let { row->JSONObject(row.payload) } }
            require(equivalent!=null&&saved?.optString("method")==method.name) { "A matching account already exists. Select it or restore it from Accounts." }
            require(opening==0L) { "Choose the existing account. Its opening balance is already recorded." }
            return@ledgerTransaction equivalent.id
        }
        repo.createAccount(name,currency,type,opening,method,null,id)
        id
    }

    /** Keep category identity stable and reuse an existing active name instead of duplicating it. */
    suspend fun createDraftCategory(candidateId:String,id:String,name:String,expectedPayload:String?=null):String=repo.ledgerTransaction {
        val j=reviewable(candidateId,expectedPayload)
        val label=name.trim()
        val normalized=CategoryResolver.normalize(label)
        require(normalized.isNotBlank()) { "Enter a category name." }
        val categories=repo.metadata(listOf("category")).categoryRows()
        val matches=categories.filter { c->listOf(c.english,c.arabic).any { CategoryResolver.normalize(it)==normalized } }
        if(matches.isNotEmpty()) {
            val existing=matches.singleOrNull()?.takeIf { it.archivedAt==null }
            require(existing!=null) { "A matching category already exists. Select it or restore it from Categories." }
            return@ledgerTransaction existing.id
        }
        require(repo.dao.document(id)==null) { "This category was already saved. Review the current choices." }
        val groceryFood = normalized == "food" && j.optString("suggestedCategory") == "Food"
        repo.saveCategory(if (groceryFood) Category(id, "Food", "الطعام", "🍽", "#D9B76A", listOf("food", "طعام", "اكل"))
            else Category(id,label,label,"lucide:wallet","#D9B76A",listOf(label)))
        id
    }

    private fun checkReviewedCurrency(j:JSONObject,amount:Money,currencyCorrected:Boolean) {
        val recorded=j.optional("currency")
        require(recorded==null||recorded==amount.currency.name||currencyCorrected) { "Review the spoken currency before using a different account currency." }
        require(j.optional("unsupportedCurrency")==null||currencyCorrected) { "Review the unsupported spoken currency before confirming." }
    }

    suspend fun confirm(candidateId:String,account:String,category:String,amount:Money,kind:EntryKind,at:Instant,existingEntryId:String?=null,separatePayment:Boolean=false,approve:Boolean=false,currencyCorrected:Boolean=false,expectedPayload:String?=null)=repo.ledgerTransaction {
        val row=repo.dao.document(candidateId)?:return@ledgerTransaction
        require(row.kind=="candidate")
        if(repo.dao.countKey(candidateId)>0||repo.dao.document("capture-link:$candidateId")!=null){repo.dao.deleteDocument(candidateId);return@ledgerTransaction}
        val j=reviewable(candidateId,expectedPayload);checkReviewedCurrency(j,amount,currencyCorrected)
        require(amount.minor>0&&kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))
        if(kind!=EntryKind.INCOME)require(repo.metadata(listOf("category")).categoryRows().any { it.id==category&&(kind==EntryKind.REFUND||it.archivedAt==null) }) { "Choose an active category" }
        val a=repo.dao.accounts().first { it.id==account };require(a.currency==amount.currency.name&&Ledger.isFundingAccount(a.domain()))
        require(at<=Instant.now().plusSeconds(60))
        val matches=repo.possiblePayments(account,amount,kind,at)
        if(existingEntryId!=null) {
            require(matches.any { it.id==existingEntryId }){"The selected record changed. Review it again."}
            val review=JSONObject().put("account",account).put("category",category).put("minor",amount.minor).put("currency",amount.currency.name).put("kind",kind.name).put("occurredAt",at.toEpochMilli())
            repo.dao.document(DocumentRow("capture-link:$candidateId","captureLink",JSONObject().put("entry",existingEntryId).put("evidence",j.getString("evidence")).put("candidate",candidateId).put("excerpt",j.optString("text")).put("review",review).toString()))
        }else {
            require(matches.isEmpty()||separatePayment){"A similar payment already exists. Link it or confirm this was a separate payment."}
            repo.postPayment(account,category,amount.minor,kind,j.getString("text"),at,candidateId,j.getString("evidence"))
        }
        if(approve)repo.dao.document(j.getString("evidence"))?.let { sourceRow->val source=JSONObject(sourceRow.payload);source.optional("sender")?.let { sender->approveTemplate(sender,j.getString("text"),account,amount.currency,kind,if(kind==EntryKind.INCOME)"income"else category) } }
        if(kind==EntryKind.EXPENSE) {
            val entry=existingEntryId?:requireNotNull(repo.dao.entryByKey(candidateId)).id
            val previous=repo.dao.documentsOfKinds(listOf("captureLearning")).maxOfOrNull { it.updatedAt }?:0
            val savedAt=maxOf(System.currentTimeMillis(),Math.incrementExact(previous));require(savedAt<Long.MAX_VALUE-1)
            repo.dao.document(DocumentRow("capture-learning:$candidateId","captureLearning",JSONObject().put("entry",entry).put("evidence",j.getString("evidence")).put("phrase",CategoryResolver.normalize(j.getString("text"))).put("category",category).toString(),savedAt))
        }
        repo.finishCandidate(candidateId,j)
    }
    /**
     * Confirms a reviewed candidate as an own-account transfer. Direction (from/to) is always the user's choice.
     * One database transaction: the transfer, the evidence link and the candidate delete commit together or not at all
     * (any failure rolls all of them back and the candidate stays reviewable for retry). The candidate id is the
     * idempotency key, so a retry after success posts nothing a second time. An existing similar transfer is only a
     * suggestion; the user must pass [separateTransfer] to post anyway. Cross-currency needs an explicit [received] amount.
     */
    suspend fun confirmTransfer(candidateId:String,fromAccount:String,toAccount:String,debit:Money,received:Money?,at:Instant,separateTransfer:Boolean=false,currencyCorrected:Boolean=false,expectedPayload:String?=null)=repo.ledgerTransaction {
        val row=repo.dao.document(candidateId)?:return@ledgerTransaction false
        require(row.kind=="candidate")
        if(repo.dao.countKey(candidateId)>0){repo.dao.deleteDocument(candidateId);return@ledgerTransaction false}
        // Imported legacy transfer records may predate evidence. A live Review confirmation
        // always supplies its expected payload and still requires its original source.
        val j=reviewable(candidateId,expectedPayload,allowMissingEvidence=expectedPayload==null);checkReviewedCurrency(j,debit,currencyCorrected)
        val evidence=j.optional("evidence")
        require(evidence==null||repo.dao.document(evidence)?.kind=="source") { "Original source is unavailable." }
        require(at<=Instant.now().plusSeconds(60))
        val accounts=repo.dao.accounts().associateBy { it.id }
        val from=requireNotNull(accounts[fromAccount]) { "Choose the account the money left." }.domain()
        val to=requireNotNull(accounts[toAccount]) { "Choose the account the money went to." }.domain()
        if(!separateTransfer) {
            val candidates=repo.dao.activePayments(from.id,EntryKind.TRANSFER.name,
                at.minusSeconds(86400).toEpochMilli(),at.plusSeconds(86400).toEpochMilli()).map { it.domain() }
            require(CaptureTransfer.possibleDuplicates(candidates,from,to,debit,at).isEmpty()) { "A similar transfer already exists. Open it, or confirm this was a separate transfer." }
        }
        val fx=repo.metadata(listOf("fx")).fxAt(at)
        val entry=CaptureTransfer.build(UUID.randomUUID().toString(),candidateId,evidence,from,to,debit,received,at,j.optString("text"),fx?.id)
        repo.post(entry)
        repo.finishCandidate(candidateId,j)
        true
    }
    suspend fun unlink(linkId:String)=repo.ledgerTransaction {
        val row=requireNotNull(repo.dao.document(linkId));require(row.kind=="captureLink")
        val link=JSONObject(row.payload)
        if(link.optBoolean("voided"))return@ledgerTransaction
        link.optional("candidate")?.let { require(linkId=="capture-link:$it") }
        val evidence=link.getString("evidence");val source=requireNotNull(repo.dao.document(evidence));require(source.kind=="source")
        val original=JSONObject(source.payload)
        // Older links have no reviewed fields; reopen them unresolved rather than guessing money.
        val review=link.optJSONObject("review")?.let { JSONObject(it.toString()) }?:JSONObject().put("occurredAt",original.optLong("seenAt",source.updatedAt))
        review.put("text",link.optional("excerpt") ?: original.getString("text")).put("evidence",evidence).put("provisional",false).put("issues",JSONArray().put("link_removed"))
        val candidate="candidate:$evidence:unlinked:"+FinancialParser.fingerprint(linkId)
        require(repo.dao.document(candidate)==null)
        val now=System.currentTimeMillis()
        repo.dao.document(DocumentRow(candidate,"candidate",review.toString(),now))
        repo.dao.document(row.copy(payload=link.put("voided",true).put("voidedAt",now).toString(),updatedAt=now))
        link.optional("candidate")?.let { id->repo.dao.document("capture-learning:$id")?.let { learning->
            require(learning.kind=="captureLearning")
            val p=JSONObject(learning.payload);require(p.getString("entry")==link.getString("entry")&&p.getString("evidence")==evidence)
            repo.dao.document(learning.copy(payload=p.put("voided",true).put("voidedAt",now).toString(),updatedAt=learning.updatedAt))
        } }
    }
    suspend fun importEnabledMessages(context:Context):Int {
        check(context.checkSelfPermission(android.Manifest.permission.READ_SMS)==PackageManager.PERMISSION_GRANTED){"SMS read permission is required"}
        val senders=repo.dao.documentsOfKinds(listOf("sender")).mapNotNull { val j=JSONObject(it.payload);if(j.optBoolean("enabled"))j.getString("sender")else null }
        if(senders.isEmpty())return 0
        var count=0
        val since=Instant.now().minusSeconds(30*86400).toEpochMilli()
        val selection="date >= ? AND address IN (${senders.joinToString(","){"?"}})"
        context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI,arrayOf("address","body","date"),selection,(listOf(since.toString())+senders).toTypedArray(),"date ASC")?.use { cursor->
            var read=0
            while(cursor.moveToNext()&&read++<5000)count+=ingest(cursor.getString(1),"sms:${cursor.getLong(2)}",cursor.getString(0),occurredAt=Instant.ofEpochMilli(cursor.getLong(2)))
        }
        return count
    }
}
class FinancialSmsReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action!=Telephony.Sms.Intents.SMS_RECEIVED_ACTION)return
        val result=goAsync();val app=context.applicationContext as VaultApp
        app.scope.launch {
            try {
                val parts=Telephony.Sms.Intents.getMessagesFromIntent(intent)
                if(parts.isNotEmpty())CaptureService(app.repository).ingest(parts.joinToString(""){it.messageBody},"sms:${parts.first().timestampMillis}",parts.first().originatingAddress,occurredAt=Instant.ofEpochMilli(parts.first().timestampMillis))
            }catch(e:Exception) { runCatching { app.repository.setting("captureAttention","A financial message could not be processed. Check the source message before entering it manually.") } }
            finally { result.finish() }
        }
    }
}
