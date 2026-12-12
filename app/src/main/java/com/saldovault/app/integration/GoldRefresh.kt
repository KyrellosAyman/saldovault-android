package com.saldovault.app.integration

import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.encodeGoldQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant

private val goldLock = Mutex()

internal suspend fun refreshGold(repo: VaultRepository, force: Boolean = false, now: Instant = Instant.now(),
    request: () -> ByteArray = { SafeHttp.request(GOLD_URL, maxBytes = 1024 * 1024) }
) = withContext(Dispatchers.IO) {
    goldLock.withLock {
        val state = repo.metadata(listOf("setting", "manualAsset"))
        if (!force && state.docs("manualAsset").none { JSONObject(it.payload).optString("kind") == "GOLD" }) return@withLock
        val prior = state.goldQuote()
        if (!force && prior != null && now < prior.fetchedAt.plusSeconds(900)) return@withLock
        val quote = parseGoldQuote(request(), now)
        require(prior == null || quote.quotedAt >= prior.quotedAt) { "Older iSagha quote" }
        repo.setting("goldQuote", encodeGoldQuote(quote))
    }
}
