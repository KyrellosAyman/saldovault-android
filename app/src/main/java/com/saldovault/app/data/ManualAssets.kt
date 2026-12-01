package com.saldovault.app.data

import com.saldovault.core.Currency
import com.saldovault.core.Ledger
import com.saldovault.core.ManualAssetAction
import com.saldovault.core.ManualAssetEvent
import com.saldovault.core.ManualAssetHeader
import com.saldovault.core.ManualAssetKind
import com.saldovault.core.ManualAssetRequest
import com.saldovault.core.ManualAssets as AssetLedger
import com.saldovault.core.ManualReceiptConsent
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

internal object ManualAssets {
    private const val HEADER = "manualAsset"
    private const val EVENT = "manualAssetEvent"

    fun ownsAccount(id:String)=AssetLedger.ownsAccount(id)
    fun ownsDocument(row:DocumentRow)=row.kind in setOf(HEADER,EVENT)||row.id.startsWith("$HEADER:")||row.id.startsWith("$EVENT:")

    fun headerRow(header:ManualAssetHeader,recorded:Instant)=DocumentRow("$HEADER:${header.id}",HEADER,JSONObject()
        .put("version",1).put("id",header.id).put("account",AssetLedger.account(header).id)
        .put("name",header.name).put("kind",header.kind.name).put("currency",header.currency.name)
        .put("costBasisMinor",header.costBasisMinor?:JSONObject.NULL).put("units",header.units?:JSONObject.NULL)
        .put("unitLabel",header.unitLabel?:JSONObject.NULL).toString(),recorded.toEpochMilli())

    fun header(row:DocumentRow):ManualAssetHeader {
        val j=JSONObject(row.payload)
        j.requireFields("version","id","account","name","kind","currency","costBasisMinor","units","unitLabel")
        val header=ManualAssetHeader(j.strictString("id"),j.strictString("name"),ManualAssetKind.valueOf(j.strictString("kind")),
            Currency.valueOf(j.strictString("currency")),if(j.isNull("costBasisMinor"))null else j.strictLong("costBasisMinor"),
            j.strictOptionalString("units"),j.strictOptionalString("unitLabel"))
        require(j.strictLong("version")==1L&&row.kind==HEADER&&row.id=="$HEADER:${header.id}")
        require(AssetLedger.normalize(header)==header&&j.strictString("account")==AssetLedger.account(header).id)
        return header
    }

    fun eventRow(event:ManualAssetEvent):DocumentRow {
        val r=event.request
        val action=when(val a=r.action) {
            is ManualAssetAction.Create->JSONObject().put("type","CREATE").put("valueMinor",a.valueMinor)
            is ManualAssetAction.Estimate->JSONObject().put("type","ESTIMATE").put("valueMinor",a.valueMinor)
            is ManualAssetAction.Dispose->JSONObject().put("type","DISPOSE").put("proceedsMinor",a.proceedsMinor)
                .put("destinationAccountId",a.destinationAccountId)
                .put("receiptConsent",a.receiptConsent?.let { consent->
                    JSONObject().put("entries",JSONArray(consent.entries.map(JsonCodec::entry))).put("reason",consent.reason)
                }?:JSONObject.NULL)
            is ManualAssetAction.Void->JSONObject().put("type","VOID").put("targetRevision",a.targetRevision).put("reason",a.reason)
        }
        val request=JSONObject().put("eventId",r.eventId).put("journalId",r.journalId).put("operationKey",r.operationKey)
            .put("expectedRevision",r.expectedRevision).put("effectiveAt",r.effectiveAt.toEpochMilli())
            .put("recordedAt",r.recordedAt.toEpochMilli()).put("evidenceId",r.evidenceId?:JSONObject.NULL).put("action",action)
        return DocumentRow("$EVENT:${r.eventId}",EVENT,JSONObject().put("version",1).put("asset",event.assetId)
            .put("revision",event.revision).put("request",request).put("journal",event.journalId?:JSONObject.NULL).toString(),
            r.recordedAt.toEpochMilli())
    }

    fun event(row:DocumentRow):ManualAssetEvent {
        val j=JSONObject(row.payload)
        j.requireFields("version","asset","revision","request","journal")
        val request=j.getJSONObject("request")
        request.requireFields("eventId","journalId","operationKey","expectedRevision","effectiveAt","recordedAt","evidenceId","action")
        val a=request.getJSONObject("action")
        val action=when(a.strictString("type")) {
            "CREATE","ESTIMATE"->{
                a.requireFields("type","valueMinor")
                val amount=a.strictLong("valueMinor")
                if(a.strictString("type")=="CREATE")ManualAssetAction.Create(amount)else ManualAssetAction.Estimate(amount)
            }
            "DISPOSE"->{
                a.requireFields("type","proceedsMinor","destinationAccountId","receiptConsent")
                val consent=if(a.isNull("receiptConsent"))null else a.getJSONObject("receiptConsent").let {
                    it.requireFields("entries","reason")
                    ManualReceiptConsent(it.getJSONArray("entries").objects().map(JsonCodec::readEntry),it.strictString("reason"))
                }
                ManualAssetAction.Dispose(a.strictLong("proceedsMinor"),a.strictString("destinationAccountId"),consent)
            }
            "VOID"->{
                a.requireFields("type","targetRevision","reason")
                ManualAssetAction.Void(Math.toIntExact(a.strictLong("targetRevision")),a.strictString("reason"))
            }
            else->throw IllegalArgumentException("Unknown asset event")
        }
        val r=ManualAssetRequest(request.strictString("eventId"),request.strictString("journalId"),request.strictString("operationKey"),
            Math.toIntExact(request.strictLong("expectedRevision")),Instant.ofEpochMilli(request.strictLong("effectiveAt")),
            Instant.ofEpochMilli(request.strictLong("recordedAt")),action,request.strictOptionalString("evidenceId"))
        require(j.strictLong("version")==1L&&row.kind==EVENT&&row.id=="$EVENT:${r.eventId}"&&row.updatedAt==r.recordedAt.toEpochMilli())
        return ManualAssetEvent(j.strictString("asset"),Math.toIntExact(j.strictLong("revision")),r,j.strictOptionalString("journal"))
    }

    fun validate(state:VaultState) {
        val rows=state.documents.filter(::ownsDocument)
        require(rows.all { it.kind in setOf(HEADER,EVENT) })
        val headers=rows.filter { it.kind==HEADER }.map(::header)
        val events=rows.filter { it.kind==EVENT }.map(::event)
        val initialEvents=events.filter { it.revision==1 }.associateBy { it.assetId }
        headers.forEach { header->
            val row=rows.single { it.id=="$HEADER:${header.id}" }
            require(row.updatedAt==initialEvents[header.id]?.request?.recordedAt?.toEpochMilli())
        }
        val sourceIds=state.docs("source").map { it.id }.toSet()
        require(events.all { it.request.evidenceId?.let(sourceIds::contains)!=false })
        AssetLedger.validate(headers,events,state.accounts.map { it.domain() },state.entries)
    }

    fun validateFunding(state:VaultState) {
        if(state.accounts.none { Ledger.isManagedAccountId(it.id)||ownsAccount(it.id) })return
        val fundingKinds=setOf("instrument","recurring","occurrence","goals","smsTemplate","candidate","captureLink","planRevision")
        for(row in state.documents.filter { it.kind in fundingKinds }) {
            val j=JSONObject(row.payload)
            val values=if(row.kind=="captureLink")listOf(j.optJSONObject("review")?.optional("account"))
                else listOf(j.optional("account"),j.optional("loanAccount"))
            require(values.filterNotNull().none { Ledger.isManagedAccountId(it)||ownsAccount(it) }) {
                "A holding or receivable cannot fund an ordinary transaction or plan"
            }
        }
    }

    private fun JSONObject.requireFields(vararg fields:String) {
        require(keys().asSequence().toSet()==fields.toSet()) { "Unexpected fields in asset data" }
    }
}
