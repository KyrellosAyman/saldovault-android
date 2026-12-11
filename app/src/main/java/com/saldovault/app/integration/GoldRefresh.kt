package com.saldovault.app.integration

import com.saldovault.app.data.VaultRepository
import com.saldovault.core.GoldQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant

private val goldLock=Mutex()
internal fun parseGoldQuote(bytes:ByteArray,now:Instant):GoldQuote {
    val j=JSONObject(String(bytes,Charsets.UTF_8))
    require(j.getString("symbol")=="XAU"&&j.optString("currency","USD")=="USD")
    return GoldQuote(j.get("price").toString().toBigDecimal().stripTrailingZeros().let { if(it.scale()<0)it.setScale(0)else it },Instant.parse(j.getString("updatedAt")),now)
}
internal suspend fun refreshGold(repo:VaultRepository,force:Boolean=false,now:Instant=Instant.now(),request:()->ByteArray={SafeHttp.request("https://api.gold-api.com/price/XAU",maxBytes=65536)})=withContext(Dispatchers.IO) {
    goldLock.withLock {
        val state=repo.metadata(listOf("setting","manualAsset"))
        if(!force&&state.docs("manualAsset").none { JSONObject(it.payload).optString("kind")=="GOLD" })return@withLock
        val prior=state.goldQuote()
        if(!force&&prior!=null&&now<prior.fetchedAt.plusSeconds(900))return@withLock
        val quote=parseGoldQuote(request(),now)
        if(prior==null||quote.quotedAt>=prior.quotedAt)repo.setting("goldQuote",JSONObject().put("usd",quote.usdPerTroyOunce.toPlainString()).put("quotedAt",quote.quotedAt.toString()).put("fetchedAt",quote.fetchedAt.toString()).toString())
    }
}
