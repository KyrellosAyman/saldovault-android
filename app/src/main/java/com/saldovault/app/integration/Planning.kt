package com.saldovault.app.integration

import android.app.NotificationManager
import android.content.Context
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.util.UUID

object PlanCodec {
    fun recurrence(id:String,j:JSONObject)=Recurrence(id,LocalDate.parse(j.getString("anchor")),LocalTime.parse(j.getString("time")),ZoneId.of(j.getString("zone")),j.getInt("every"),RepeatUnit.valueOf(j.getString("unit")),DayOfWeek.of(j.optInt("weekday",5)),j.optInt("nth",-1),j.optional("end")?.let(LocalDate::parse),j.optional("maxCount")?.toInt(),j.optJSONArray("weekdays")?.let { days->(0 until days.length()).map { DayOfWeek.of(days.getInt(it)) }.toSet() }?:setOf(DayOfWeek.of(j.optInt("weekday",5))))
    fun installment(id:String,j:JSONObject)=Installment(id,j.getLong("expectedMinor"),Instant.ofEpochMilli(j.getLong("dueAt")),j.getJSONArray("allocations").objects().filter { !it.optBoolean("voided",false) }.map { Allocation(it.getString("id"),it.getLong("principal"),it.getLong("interest"),it.getLong("fees")) })
    fun funding(s:VaultState,now:Instant):List<Funding> {
        val currentEntries by lazy { s.entries.filter { it.occurredAt<=now } }
        return funding(s,now) { account->Ledger.balance(account,currentEntries) }
    }
    fun funding(s:VaultState,now:Instant,balanceAt:(String)->Long):List<Funding> {
        val balances=mutableMapOf<String,Long>();val earlier=mutableMapOf<String,Long>()
        val accounts=s.accounts.associateBy { it.id };val rules=s.docs("recurring").associateBy { it.id }
        return s.docs("occurrence").sortedWith(compareBy<DocumentRow> { JSONObject(it.payload).getLong("dueAt") }.thenBy { it.id }).map { row->
            val j=JSONObject(row.payload);val account=j.getString("account");val installment=installment(row.id,j)
            require(accounts.getValue(account).currency==j.getString("currency"))
            val committed=earlier[account]?:0L
            val shortfall=if(installment.remaining()==0L)0L else installment.shortfall(balances.getOrPut(account){balanceAt(account)},committed)
            earlier[account]=Math.addExact(committed,installment.remaining())
            val warning=rules[j.getString("rule")]?.let { rule->val r=JSONObject(rule.payload);val lead=r.getInt("lead");require(lead in 0..90);installment.warningDue(now,ZoneId.of(r.getString("zone")),lead.toLong()) }?:false
            Funding(row,installment,shortfall,warning)
        }
    }
}
data class Funding(val row:DocumentRow,val installment:Installment,val shortfallMinor:Long,val warningDue:Boolean)
class PlanningService(private val repo:VaultRepository) {
    suspend fun create(name:String,account:String,category:String,amount:Long,r:Recurrence,lead:Int=7,auto:Boolean=false,loanAccount:String?=null)=repo.db.withTransaction {
        require(name.isNotBlank()&&amount>0&&lead in 0..90)
        val a=repo.dao.accounts().first { it.id==account };require(Ledger.isFundingAccount(a.domain()))
        require(repo.metadata(listOf("category")).categoryRows().any { it.id==category&&it.archivedAt==null }) { "Choose an active category" }
        if(loanAccount!=null){val loan=repo.dao.accounts().first { it.id==loanAccount };require(loan.id!=a.id&&loan.currency==a.currency&&loan.type=="LIABILITY"&&!loan.archived)}
        val previous=repo.dao.document(r.id);require(previous==null||previous.kind=="recurring")
        val old=previous?.let { JSONObject(it.payload) };val now=Instant.now()
        val j=JSONObject().put("name",name).put("account",account).put("loanAccount",loanAccount).put("category",category).put("minor",amount).put("currency",a.currency).put("anchor",r.anchor.toString()).put("time",r.time.toString()).put("zone",r.zone.id).put("every",r.every).put("unit",r.unit.name).put("weekday",r.weekday.value).put("nth",r.nth).put("end",r.end?.toString()).put("maxCount",r.maxCount).put("weekdays",JSONArray(r.weekdays.sorted().map { it.value })).put("lead",lead).put("auto",auto).put("autoConsent",auto).put("active",old?.optBoolean("active",true)?:true)
        val fields=j.keys().asSequence().toSet()
        val unchanged=old!=null&&fields==old.keys().asSequence().filter { it !in setOf("version","effectiveFrom") }.toSet()&&fields.all { j.opt(it).toString()==old.opt(it).toString() }
        if(!unchanged) {
            j.put("version",Math.addExact(old?.optInt("version",1)?:0,1))
            if(old!=null)j.put("effectiveFrom",now.toEpochMilli())
            repo.dao.document(DocumentRow(r.id,"recurring",j.toString()))
            if(old!=null) {
                for(row in repo.dao.documents().filter { it.kind=="occurrence" }) {
                    val occurrence=JSONObject(row.payload)
                    if(occurrence.getString("rule")!=r.id||occurrence.getLong("dueAt")<=now.toEpochMilli()||occurrence.has("preparedAt")||occurrence.getJSONArray("allocations").length()>0)continue
                    val date=LocalDate.parse(occurrence.getString("localDate"));val replacement=r.between(date,date).singleOrNull()
                    if(replacement==null)repo.dao.deleteDocument(row.id)
                    else if(!replacement.dueAt.isBefore(now))repo.dao.document(row.copy(payload=occurrencePayload(r.id,j,replacement),updatedAt=System.currentTimeMillis()))
                }
                repo.dao.document(DocumentRow("cursor:${r.id}","cursor",now.atZone(r.zone).toLocalDate().minusDays(1).toString()))
            }
        }
        sync(now)
    }.also { repo.recheckFunding() }
    private fun occurrencePayload(rule:String,j:JSONObject,o:Occurrence)=JSONObject().put("rule",rule).put("ruleVersion",j.optInt("version",1)).put("autoConsent",j.optBoolean("auto",false)&&j.opt("autoConsent")==true).put("name",j.getString("name")).put("account",j.getString("account")).put("loanAccount",j.optional("loanAccount")).put("category",j.getString("category")).put("currency",j.getString("currency")).put("expectedMinor",j.getLong("minor")).put("dueAt",o.dueAt.toEpochMilli()).put("localDate",o.date.toString()).put("allocations",JSONArray()).toString()
    suspend fun sync(now:Instant)=repo.db.withTransaction {
        val rules=repo.dao.documentsOfKinds(listOf("recurring"))
        for(row in rules) {
            val j=JSONObject(row.payload);if(!j.optBoolean("active",true))continue
            val r=PlanCodec.recurrence(row.id,j);val horizon=now.atZone(r.zone).toLocalDate().plusDays(90)
            val cursor=repo.dao.document("cursor:${r.id}")?.payload?.let(LocalDate::parse)?:r.anchor.minusDays(1)
            val dates=repo.dao.documentsOfKinds(listOf("occurrence")).map { JSONObject(it.payload) }
                .filter { it.getString("rule")==r.id }.mapTo(mutableSetOf()) { it.getString("localDate") }
            var start=cursor.plusDays(1);var batches=0
            while(start<=horizon&&batches++<24) {
                val stop=minOf(horizon,start.plusDays(89))
                for(o in r.between(start,stop))if(o.dueAt.toEpochMilli()>=j.optLong("effectiveFrom",Long.MIN_VALUE)&&dates.add(o.date.toString())) {
                    require(repo.dao.document(o.key)==null) { "Occurrence identity conflicts with existing data" }
                    repo.dao.document(DocumentRow(o.key,"occurrence",occurrencePayload(r.id,j,o)))
                }
                repo.dao.document(DocumentRow("cursor:${r.id}","cursor",stop.toString()));start=stop.plusDays(1)
            }
        }
        // Legacy auto=true was a default, so both the rule and its original occurrence need consent.
        val enabled=rules.filter { JSONObject(it.payload).let { j->j.optBoolean("active",true)&&j.optBoolean("auto",false)&&j.opt("autoConsent")==true } }.map { it.id }.toSet()
        if(enabled.isEmpty())return@withTransaction
        val s=repo.metadata(listOf("recurring","occurrence"))
        val eligible=s.docs("occurrence").filter { JSONObject(it.payload).let { j->
            j.getString("rule") in enabled&&j.opt("autoConsent")==true&&!j.has("preparedAt")&&
                j.getLong("dueAt")<=now.toEpochMilli()&&j.getJSONArray("allocations").length()==0&&
                s.accounts.any { it.id==j.getString("account")&&!it.archived }
        } }.map { it.id }.toSet()
        if(eligible.isNotEmpty())for(funding in fundingAt(s,now))if(funding.row.id in eligible&&funding.shortfallMinor==0L) {
            val row=funding.row
            repo.dao.document(row.copy(payload=JSONObject(row.payload).put("preparedAt",now.toEpochMilli()).toString(),updatedAt=System.currentTimeMillis()))
        }
    }

    private suspend fun fundingAt(state:VaultState,now:Instant):List<Funding> {
        val accounts=state.docs("occurrence").mapNotNull { row->
            val payload=JSONObject(row.payload)
            payload.getString("account").takeIf { PlanCodec.installment(row.id,payload).remaining()!=0L }
        }.distinct()
        val balances=accounts.associateWith { account->
            val amount=repo.exactBalance(account,now)
            if(amount.bitLength()>63)throw ArithmeticException("Balance exceeds supported integer range")
            amount.toLong()
        }
        return PlanCodec.funding(state,now,balances::getValue)
    }

    suspend fun checkFunding(context:Context,now:Instant)=repo.db.withTransaction {
        val state=repo.metadata(listOf("recurring","occurrence","notice"))
        if(state.documents.isEmpty())return@withTransaction
        val active=fundingAt(state,now).filter { it.warningDue&&(it.shortfallMinor>0||now>it.installment.dueAt) }.associateBy {
            "notice:${it.row.id}:${if(now>it.installment.dueAt)"overdue"else"warning"}"
        }
        val manager=context.getSystemService(NotificationManager::class.java)
        // Snapshot before cancellation so every colliding legacy identity can migrate.
        val legacy=manager.activeNotifications.filter { it.tag==null&&it.notification.channelId=="finance" }.map { it.id }.toSet()
        for(old in state.docs("notice")) {
            val j=JSONObject(old.payload)
            if(!j.has("occurrence")||old.id in active)continue
            manager.cancel(old.id,0)
            if(old.id.hashCode() in legacy)manager.cancel(old.id.hashCode())
            val payload=j.put("resolved",true).put("shortfallMinor",0).toString()
            if(payload!=old.payload)repo.dao.document(old.copy(payload=payload,updatedAt=System.currentTimeMillis()))
        }
        for((key,funding)in active) {
            val old=repo.dao.document(key);val j=old?.let { JSONObject(it.payload) }?:JSONObject()
            val notified=j.optBoolean("notified",false)
            val delivered=if(key.hashCode() in legacy)VaultJobs.notice(context,key,"Installment needs attention","Open SaldoVault to review funding and actual payment",silentMigration=true)||notified
                else notified||VaultJobs.notice(context,key,"Installment needs attention","Open SaldoVault to review funding and actual payment")
            val payload=j.put("occurrence",funding.row.id).put("stage",if(now>funding.installment.dueAt)"overdue"else"warning").put("shortfallMinor",funding.shortfallMinor).put("resolved",false).put("notified",delivered).toString()
            if(payload!=old?.payload)repo.dao.document(DocumentRow(key,"notice",payload))
        }
    }
    suspend fun settle(id:String,paymentId:String,principal:Long,interest:Long,fees:Long,paidAt:Instant,existingEntryId:String?=null,separatePayment:Boolean=false)=repo.ledgerTransaction {
        require(paidAt<=Instant.now().plusSeconds(60))
        val row=requireNotNull(repo.dao.document(id));val j=JSONObject(row.payload)
        require(j.getJSONArray("allocations").objects().none { it.getString("id")==paymentId&&it.optBoolean("voided",false) }){"A voided payment identity cannot be reused"}
        val previous=PlanCodec.installment(id,j);val allocation=Allocation(paymentId,principal,interest,fees);val next=previous.allocate(allocation)
        if(next==previous)return@ledgerTransaction
        val settlementKey="$id:$paymentId:settlement";val reclassificationKey="reclassify:$id:$paymentId"
        require(repo.dao.countKey(settlementKey)==0&&repo.dao.countKey(reclassificationKey)==0) { "Payment identity conflicts with an existing settlement" }
        val account=j.getString("account");val name=j.getString("name")
        val amount=Money(allocation.total(),Currency.valueOf(j.getString("currency")))
        val s=repo.snapshot();val from=s.accounts.first { it.id==account }.domain()
        val matches=repo.possiblePayments(account,amount,EntryKind.EXPENSE,paidAt)
        val original=existingEntryId?.let { selected->
            val e=matches.firstOrNull { it.id==selected }
            require(e!=null&&e.kind==EntryKind.EXPENSE){"Choose an unreversed expense with this exact payment amount and date"}
            require(e.postings.filter { it.accountId!=account }.all { p->s.accounts.first { it.id==p.accountId }.type=="EXPENSE" })
            require(s.docs("occurrence").none { other->JSONObject(other.payload).getJSONArray("allocations").objects().any { !it.optBoolean("voided",false)&&it.optional("matchedEntry")==selected } }){"This bank record is already matched to an installment"}
            repo.post(e.reversal(reclassificationKey,e.occurredAt).copy(note="Matched to actual installment · $name"))
            e
        }
        require(matches.isEmpty()||original!=null||separatePayment){"A similar payment exists. Match it or confirm a separate payment."}
        val principalAccount=s.accounts.first { it.id==(j.optional("loanAccount")?:"${j.getString("category")}:${from.currency}") }.domain()
        val chargesAccount=s.accounts.first { it.id=="interest:${from.currency}" }.domain()
        val fx=original?.fxSnapshotId?:s.fxAt(paidAt)?.id
        repo.post(Ledger.installment(UUID.randomUUID().toString(),settlementKey,from,principalAccount,chargesAccount,principal,Math.addExact(interest,fees),paidAt,name,fx,original?.evidenceId))
        j.getJSONArray("allocations").put(JSONObject().put("id",paymentId).put("principal",principal).put("interest",interest).put("fees",fees).put("paidAt",paidAt.toEpochMilli()).put("matchedEntry",original?.id))
        repo.dao.document(row.copy(payload=j.toString(),updatedAt=System.currentTimeMillis()))
    }
    suspend fun voidPayment(id:String,paymentId:String,reason:String)=repo.ledgerTransaction {
        require(reason.isNotBlank())
        val row=requireNotNull(repo.dao.document(id));val j=JSONObject(row.payload)
        val allocation=j.getJSONArray("allocations").objects().first { it.getString("id")==paymentId }
        if(allocation.optBoolean("voided",false))return@ledgerTransaction
        val s=repo.snapshot();val key="$id:$paymentId:settlement"
        val original=s.entries.singleOrNull { it.idempotencyKey==key }
        require(original!=null&&original.kind==EntryKind.INSTALLMENT){"Original installment journal is missing"}
        require(s.entries.none { it.reversesId==original.id }){"The selected record changed. Review it again."}
        require(s.docs("occurrence").sumOf { other->JSONObject(other.payload).getJSONArray("allocations").objects().count { "${other.id}:${it.getString("id")}:settlement"==key } }==1){"Payment identity conflicts with another allocation"}
        val accounts=s.accounts.associate { it.id to it.domain().copy(archived=false) }
        val from=accounts.getValue(j.getString("account"));require(j.getString("currency")==from.currency.name)
        val expected=Ledger.installment(original.id,key,from,
            accounts.getValue(j.optional("loanAccount")?:"${j.getString("category")}:${from.currency}"),
            accounts.getValue("interest:${from.currency}"),allocation.getLong("principal"),
            Math.addExact(allocation.getLong("interest"),allocation.getLong("fees")),original.occurredAt,original.note,original.fxSnapshotId,original.evidenceId)
        val order=compareBy<Posting>({it.accountId},{it.signedMinor},{it.currency.name},{it.categoryId})
        require(original.postings.sortedWith(order)==expected.postings.sortedWith(order)){"Payment allocation does not match its original journal"}
        val reversalKey="void-allocation:${original.id}";val restoredKey="restored-match:$id:$paymentId"
        require(repo.dao.countKey(reversalKey)==0&&repo.dao.countKey(restoredKey)==0){"The selected record changed. Review it again."}
        val reclassification=s.entries.singleOrNull { it.idempotencyKey=="reclassify:$id:$paymentId" }
        val matchedId=allocation.optional("matchedEntry")
        require((matchedId==null)==(reclassification==null)){"The selected record changed. Review it again."}
        val matched=matchedId?.let { entryId->
            val bank=requireNotNull(s.entries.singleOrNull { it.id==entryId }){"Original payment journals are missing"}
            val amount=Money(Allocation(paymentId,allocation.getLong("principal"),allocation.getLong("interest"),allocation.getLong("fees")).total(),from.currency)
            require(bank.kind==EntryKind.EXPENSE&&RecordMatcher.possible(listOf(bank),from.id,amount,EntryKind.EXPENSE,original.occurredAt).singleOrNull()==bank){"The selected record changed. Review it again."}
            require(bank.postings.filter { it.accountId!=from.id }.all { accounts.getValue(it.accountId).type==AccountType.EXPENSE }){"The selected record changed. Review it again."}
            require(original.evidenceId==bank.evidenceId&&(bank.fxSnapshotId==null||original.fxSnapshotId==bank.fxSnapshotId)){"The selected record changed. Review it again."}
            val reclassified=requireNotNull(reclassification)
            require(reclassified.kind==EntryKind.REVERSAL&&reclassified.reversesId==bank.id&&reclassified.occurredAt==bank.occurredAt&&
                reclassified.fxSnapshotId==bank.fxSnapshotId&&reclassified.evidenceId==bank.evidenceId&&
                reclassified.postings.sortedWith(order)==bank.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedWith(order)){"The selected record changed. Review it again."}
            require(s.entries.filter { it.reversesId==bank.id }.singleOrNull()==reclassified){"The selected record changed. Review it again."}
            require(s.entries.none { it.reversesId==reclassified.id }){"The selected record changed. Review it again."}
            require(s.docs("occurrence").sumOf { other->JSONObject(other.payload).getJSONArray("allocations").objects().count { !it.optBoolean("voided",false)&&it.optional("matchedEntry")==bank.id } }==1){"This bank record is already matched to an installment"}
            bank
        }
        repo.post(original.reversal(reversalKey,original.occurredAt).copy(note="Payment correction: $reason"))
        matched?.let { repo.post(it.copy(id=UUID.randomUUID().toString(),idempotencyKey=restoredKey,note=it.note+" · installment match undone")) }
        allocation.put("voided",true).put("voidReason",reason).put("voidedAt",System.currentTimeMillis())
        // JSONArray.objects() returns the live JSON objects; retain them for the audit trail.
        repo.dao.document(row.copy(payload=j.toString(),updatedAt=System.currentTimeMillis()))
    }
}
