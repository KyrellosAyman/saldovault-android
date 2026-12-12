package com.saldovault.app.data

import com.saldovault.core.GoldQuote
import org.json.JSONObject
import java.time.Instant

private const val SOURCE = "isagha-eg-buy-per-gram-v1"

internal fun encodeGoldQuote(quote: GoldQuote): String {
    val bids = JSONObject()
    quote.buyEgpPerGram.forEach { (karat, price) -> bids.put(karat.toString(), price.toPlainString()) }
    return JSONObject().put("source", SOURCE).put("egp", bids)
        .put("quotedAt", quote.quotedAt.toString()).put("fetchedAt", quote.fetchedAt.toString()).toString()
}

// Legacy USD snapshots must never suppress the first local refresh, even after restore.
internal fun decodeGoldQuote(payload: String): GoldQuote? = runCatching {
    val j = JSONObject(payload)
    require(j.getString("source") == SOURCE)
    val bids = j.getJSONObject("egp")
    GoldQuote(GoldQuote.listed.associateWith { bids.getString(it.toString()).toBigDecimal() },
        Instant.parse(j.getString("quotedAt")), Instant.parse(j.getString("fetchedAt")))
}.getOrNull()
