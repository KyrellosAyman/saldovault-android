package com.saldovault.app.integration

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.room.withTransaction
import com.saldovault.app.VaultApp
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

class CaptureService(private val repo:VaultRepository) {
    suspend fun approveTemplate(sender:String,text:String,account:String,currency:Currency,kind:EntryKind,category:String) {
        val signature=SmsTemplate.shape(text)
        repo.dao.document(DocumentRow("sms-template:"+FinancialParser.fingerprint("$sender:$signature"),"smsTemplate",JSONObject().put("sender",sender).put("signature",signature).put("account",account).put("currency",currency.name).put("kind",kind.name).put("category",category).put("enabled",true).toString()))
    }
    private fun template(row:DocumentRow):SmsTemplate? {
        val j=JSONObject(row.payload)
        if(!j.optBoolean("enabled"))return null
        return SmsTemplate(j.getString("sender"),j.getString("signature"),j.getString("account"),Currency.valueOf(j.getString("currency")),EntryKind.valueOf(j.getString("kind")),j.getString("category"))
    }
    suspend fun ingest(text:String,sourceId:String,sender:String?=null,replaceDraft:Boolean=false,provisional:Boolean=false,occurredAt:Instant=Instant.now()):Int = repo.db.withTransaction {
        val evidenceId="source:"+FinancialParser.fingerprint(if(replaceDraft)sourceId else sourceId+":"+text)
        if(repo.dao.document(evidenceId)!=null&&!replaceDraft)return@withTransaction 0
        val s=repo.snapshot()
        if(sender!=null&&s.docs("sender").none { val j=JSONObject(it.payload);j.optString("sender")==sender&&j.optBoolean("enabled") })return@withTransaction 0
        val instruments=s.docs("instrument").map { val j=JSONObject(it.payload);Instrument(j.getString("account"),PaymentMethod.valueOf(j.getString("method")),j.optional("suffix")) }
        val learned=s.docs("learned").associate { val j=JSONObject(it.payload);j.getString("phrase") to j.getString("category") }
        val possibleDuplicate=sender!=null&&s.docs("source").any { val j=JSONObject(it.payload);j.optString("sender")==sender&&j.optString("text")==text&&kotlin.math.abs(j.optLong("seenAt",0)-occurredAt.toEpochMilli())<=24*3600*1000L }
        val candidates=FinancialParser.parse(text,s.accounts.map { it.domain() },instruments,s.categoryRows(),learned).map { if(possibleDuplicate)it.copy(issues=it.issues+"possible_duplicate")else it }
        run {
            if(repo.dao.document(evidenceId)!=null&&!replaceDraft)return@withTransaction 0
            if(replaceDraft)repo.dao.documentsByPrefix("candidate","candidate:$evidenceId:%").forEach { repo.dao.deleteDocument(it.id) }
            repo.dao.document(DocumentRow(evidenceId,"source",JSONObject().put("text",text).put("sender",sender).put("sourceId",sourceId).put("seenAt",occurredAt.toEpochMilli()).toString()))
            for((index,c) in candidates.withIndex()) {
                val key="candidate:$evidenceId:$index"
                val automatic=if(sender!=null&&!provisional)s.docs("smsTemplate").mapNotNull(::template).mapNotNull { it.trusted(c,sender) }.distinctBy { listOf(it.accountId,it.categoryId,it.kind) }.singleOrNull()else null
                if(automatic!=null) {
                    repo.postPayment(automatic.accountId!!,automatic.categoryId!!,automatic.amount!!.minor,automatic.kind!!,automatic.text,occurredAt,key,evidenceId)
                    repo.dao.document(DocumentRow("capture-result:$key","captureResult",JSONObject().put("evidence",evidenceId).put("status","automatically_posted").put("key",key).toString()))
                }else repo.dao.document(DocumentRow(key,"candidate",JSONObject().put("evidence",evidenceId).put("provisional",provisional).put("occurredAt",occurredAt.toEpochMilli()).put("text",c.text).put("minor",c.amount?.minor).put("currency",c.amount?.currency?.name).put("kind",c.kind?.name).put("method",c.method?.name).put("account",c.accountId).put("category",c.categoryId).put("issues",JSONArray(c.issues.toList())).toString()))
            }
        }
        candidates.size
    }
    suspend fun importEnabledMessages(context:Context):Int {
        check(context.checkSelfPermission(android.Manifest.permission.READ_SMS)==PackageManager.PERMISSION_GRANTED){"SMS read permission is required"}
        val senders=repo.snapshot().docs("sender").mapNotNull { val j=JSONObject(it.payload);if(j.optBoolean("enabled"))j.getString("sender")else null }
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
