package com.saldovault.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.Currency
import com.saldovault.core.FxSnapshot
import kotlinx.coroutines.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.*
import org.junit.Assert.*
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class FxRefreshTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="fx-refresh-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private fun quote(id:String,at:Instant)=FxSnapshot(id,"Synthetic",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50")))
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){42})).build()
        repo=VaultRepository(db);repo.seed()
    }
    @After fun close() { db.close();context.deleteDatabase(name) }
    @Test fun futureClientClockCannotPublishFutureQuotes()=runBlocking {
        val before=repo.fingerprint()
        assertTrue("Untrusted fetchedAt must not authorize a future effectiveAt",runCatching { repo.saveFx(quote("future",Instant.now().plusSeconds(86400))) }.isFailure)
        assertEquals(before,repo.fingerprint())
    }
    @Test fun racingStaleResponseAndRevisionNeverReplaceNewerHistory()=runBlocking {
        val now=Instant.ofEpochMilli(System.currentTimeMillis()-10000);val older=quote("older",now.minusSeconds(86400));val fresh=quote("fresh",now)
        repo.saveFx(older);repo.saveFx(fresh)
        val before=repo.fingerprint()
        val results=coroutineScope { List(5) { async(Dispatchers.IO) { runCatching { repo.saveFx(older.copy(id="late-$it")) } } }.awaitAll() }
        assertTrue(results.all { it.isFailure });assertEquals(before,repo.fingerprint())
        val revised=fresh.copy(perUsd=fresh.perUsd+(Currency.EGP to BigDecimal("55")),fetchedAt=now.plusSeconds(1))
        repo.saveFx(revised)
        val s=repo.snapshot();assertEquals(fresh,s.fxSnapshots().single { it.id=="fresh" })
        assertEquals(BigDecimal("55"),s.latestFx()!!.perUsd.getValue(Currency.EGP))
        assertTrue(s.latestFx()!!.id.startsWith("fresh:revision:"))
        repo.saveFx(fresh.copy(fetchedAt=now.plusSeconds(2)))
        val reverted=repo.snapshot()
        assertEquals("The latest observed A must replace B without rewriting either history row",BigDecimal("50"),reverted.latestFx()!!.perUsd.getValue(Currency.EGP))
        assertEquals(fresh,reverted.fxSnapshots().single { it.id=="fresh" })
        assertTrue(runCatching { fresh.copy(perUsd=fresh.perUsd-Currency.EUR) }.isFailure)
        assertTrue(runCatching { fresh.copy(perUsd=fresh.perUsd+(Currency.EGP to BigDecimal.ZERO)) }.isFailure)
    }
}
