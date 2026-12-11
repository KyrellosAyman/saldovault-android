package com.saldovault.app.integration

import androidx.room.withTransaction
import com.saldovault.app.data.*
import org.json.JSONObject
import java.time.Instant

/** Once evidence is linked to money, transcript editing never silently changes or re-posts that money. */
suspend fun CaptureService.editDiary(repo:VaultRepository,id:String,text:String,reason:String,key:String)=repo.db.withTransaction {
    val revisionId="transcriptRevision:$id:$key"
    if(repo.dao.document(revisionId)!=null)return@withTransaction
    require(reason.isNotBlank()&&reason.length<=500&&text.length<=2_000_000)
    val row=requireNotNull(repo.dao.document(id));require(row.kind=="voice")
    val voice=JSONObject(row.payload);require(!voice.optBoolean("transcriptCleared"));require(voice.optString("status") in setOf("ready","restored","partial")) { "Finish processing before editing the transcript" }
    val s=repo.snapshot();val sources=s.docs("source").filter { source->val name=JSONObject(source.payload).optString("sourceId");name=="voice:$id"||name.startsWith("voice:$id:revision:") }.map { it.id }.toSet()
    val posted=s.entries.any { it.evidenceId in sources }||s.docs("captureLink").any { JSONObject(it.payload).getString("evidence") in sources }
    val before=voice.optString("transcript")
    repo.dao.document(DocumentRow(revisionId,"transcriptRevision",JSONObject().put("session",id).put("before",before).put("after",text).put("reason",reason).put("postedEvidence",posted).put("at",System.currentTimeMillis()).toString()))
    if(!voice.has("originalTranscript"))voice.put("originalTranscript",before)
    voice.put("transcript",text).put("manualEdit",true).put("postedEvidence",posted).put("revision",voice.optInt("revision",0)+1)
    repo.dao.document(row.copy(payload=voice.toString(),updatedAt=System.currentTimeMillis()))
    if(!posted) {
        s.docs("candidate").filter { JSONObject(it.payload).getString("evidence") in sources }.forEach { repo.dao.deleteDocument(it.id) }
        if(text.isNotBlank())ingest(text,"voice:$id:revision:$key",replaceDraft=true,provisional=false,occurredAt=Instant.ofEpochMilli(voice.optLong("startedAt",row.updatedAt)))
    }
}
