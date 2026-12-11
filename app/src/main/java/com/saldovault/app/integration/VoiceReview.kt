package com.saldovault.app.integration

import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.FinancialParser
import org.json.JSONObject

// Only final, explicitly reviewed voice drafts qualify. Audio retention, journal
// evidence and edit history have separate lifetimes. Never delete a voice row
// that owns audio chunks (including those in portable backups).
private fun voiceSession(source: String): String? =
    source.takeIf { it.startsWith("voice:") }?.removePrefix("voice:")
        ?.substringBefore(":revision:")?.takeIf { it.matches(Regex("[a-zA-Z0-9-]+")) }

internal suspend fun VaultRepository.rememberVoiceDrafts(source: String, evidence: String, count: Int) {
    val id = voiceSession(source) ?: return
    val row = dao.document(id)?.takeIf { it.kind == "voice" } ?: return
    val note = JSONObject(row.payload)
    note.put("draftEvidence", evidence).put("draftCount", count)
    dao.document(row.copy(payload = note.toString()))
}

// Called within the same Room write transaction as the decision. A stale
// decision, provisional refresh or failed ledger write cannot clear a note.
internal suspend fun VaultRepository.finishCandidate(candidateId: String, draft: JSONObject) {
    dao.deleteDocument(candidateId)
    val evidence = draft.optional("evidence") ?: return
    val source = dao.document(evidence)?.takeIf { it.kind == "source" } ?: return
    val sourceId = JSONObject(source.payload).optString("sourceId")
    val id = voiceSession(sourceId) ?: return
    val row = dao.document(id)?.takeIf { it.kind == "voice" } ?: return
    val note = JSONObject(row.payload)
    if (note.optString("draftEvidence", evidence) != evidence) return
    if (!note.has("draftEvidence") && note.optString("transcript") != JSONObject(source.payload).optString("text")) return
    if (dao.documentsOfKinds(listOf("candidate")).any { JSONObject(it.payload).optString("evidence") == evidence }) return
    note.put("reviewComplete", true).put("draftEvidence", evidence)
    if (note.optString("status")=="processing") {
        dao.document(row.copy(payload=note.toString()))
    } else clearReviewedVoice(row, note)
}

private suspend fun VaultRepository.clearReviewedVoice(row: DocumentRow, note: JSONObject) {
    if (note.optString("status") !in setOf("ready", "restored") || note.has("processingError") ||
        note.has("error") || note.optBoolean("reviewAudio") || note.optBoolean("transcriptCleared")) return
    val chunks = dao.documentsByPrefix("voicechunk", "chunk:" + row.id + ":%")
    if (chunks.any { JSONObject(it.payload).optString("status") != "done" }) return
    for (chunk in chunks) {
        val payload = JSONObject(chunk.payload)
        payload.remove("transcript")
        payload.remove("automaticPreview")
        dao.document(chunk.copy(payload = payload.toString()))
    }
    // An all-dismissed session has no financial evidence to retain.
    val evidence=note.optional("draftEvidence")
    if(evidence!=null && note.optBoolean("reviewComplete") && !dao.hasPostedEvidence(evidence) &&
        dao.documentsOfKinds(listOf("captureLink")).none { JSONObject(it.payload).optString("evidence")==evidence }) {
        val original=dao.document(evidence)
        if(original?.kind=="source" && voiceSession(JSONObject(original.payload).optString("sourceId"))==row.id)
            dao.deleteDocument(evidence)
    }
    note.remove("originalTranscript")
    note.put("transcript", "").put("transcriptCleared", true)
    dao.document(row.copy(payload = note.toString()))
}

// Sweep on successful finalization as well, including legacy posted notes.
// Pre-upgrade notes without a recorded decision might never have had drafts.
internal suspend fun VaultRepository.clearCompletedTranscripts() = db.withTransaction {
    val pending = dao.documentsOfKinds(listOf("candidate")).map { JSONObject(it.payload).optString("evidence") }.toSet()
    val links = dao.documentsOfKinds(listOf("captureLink")).map { JSONObject(it.payload) }
        .filterNot { it.optBoolean("voided") }.map { it.optString("evidence") }.toSet()
    for (row in dao.documentsOfKinds(listOf("voice"))) {
        val note = JSONObject(row.payload)
        if (note.optString("status") !in setOf("ready","restored") || note.optBoolean("transcriptCleared") ||
            note.optString("transcript").isBlank() || voiceSession("voice:" + row.id) != row.id) continue
        val evidence = note.optional("draftEvidence") ?: ("source:" + FinancialParser.fingerprint("voice:" + row.id))
        if (evidence in pending || note.optInt("draftCount", -1) == 0) continue
        if (!note.optBoolean("reviewComplete") && evidence !in links && !dao.hasPostedEvidence(evidence)) continue
        val source = dao.document(evidence)?.takeIf { it.kind == "source" } ?: continue
        val original = JSONObject(source.payload)
        if (voiceSession(original.optString("sourceId")) != row.id ||
            original.optString("text") != note.optString("transcript")) continue
        clearReviewedVoice(row, note)
    }
}
