package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.integration.*
import com.saldovault.core.Currency
import org.junit.Test
import org.junit.Assert.*
import java.math.BigDecimal
import java.time.*
import androidx.room.Room
import com.saldovault.app.data.*
import com.saldovault.core.FxSnapshot
import kotlinx.coroutines.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.UUID

class FxProviderTest {
    private val now=Instant.parse("2026-10-28T12:00:00Z")
    private val clock=Clock.fixed(now,ZoneOffset.UTC)
    private val primary="""{"result":"success","base_code":"USD","time_last_update_unix":1793145600,"time_next_update_unix":1793232000,"rates":{"USD":1,"EUR":0.9,"EGP":48.7}}"""
    private val fallback="""{"date":"2026-10-28","usd":{"usd":1,"eur":0.8,"egp":49.9}}"""
    @Test fun primaryAndCompleteFreeFallbackNeverMixQuotes() {
        val requested=mutableListOf<String>()
        val primaryQuote=FxClient({ url->requested+=url;primary.toByteArray() },clock).latest()
        assertEquals(1,requested.size);assertEquals("ExchangeRate-API",primaryQuote.provider)
        for(failure in listOf("http","missing","future","zero")) {
            requested.clear()
            val q=FxClient({ url->requested+=url
                if(url.contains("open.er-api.com"))when(failure) {
                    "http"->throw RemoteFailure(503)
                    "missing"->primary.replace("\"EUR\":0.9,","").toByteArray()
                    "future"->primary.replace("1793145600","1993145600").toByteArray()
                    else->primary.replace("\"EGP\":48.7","\"EGP\":0").toByteArray()
                }else fallback.toByteArray()
            },clock).latest()
            assertEquals(2,requested.size);assertEquals("Fawaz exchange-api",q.provider)
            assertEquals(Currency.entries.toSet(),q.perUsd.keys);assertEquals(BigDecimal("0.8"),q.perUsd[Currency.EUR]);assertEquals(BigDecimal("49.9"),q.perUsd[Currency.EGP])
            assertTrue(requested.all { it.startsWith("https://open.er-api.com/")||it.startsWith("https://latest.currency-api.pages.dev/") })
        }
    }
    @Test fun exhaustedFallbackKeepsProviderDeadlinesIndependent() {
        val deadline=now.plusSeconds(7200);var calls=0
        val client=FxClient({ url->calls++;if(url.contains("open.er-api.com"))throw RemoteFailure(429,deadline)else throw RemoteFailure(503) },clock)
        val error=runCatching { client.latest() }.exceptionOrNull()
        assertEquals(2,calls);assertTrue(error is RemoteFailure)
        assertEquals(deadline,client.primaryRetryAt)
        assertEquals("A transient fallback failure must retain its own retry policy",503,(error as RemoteFailure).status)
        assertNull(error.retryAt)
    }
    @Test fun cancellationDoesNotTryAnotherProvider() {
        var calls=0;val cancelled=CancellationException("Cancelled QA request")
        val error=runCatching { FxClient({ calls++;throw cancelled },clock).latest() }.exceptionOrNull()
        assertSame(cancelled,error);assertEquals(1,calls)
    }
    @Test fun successfulFallbackRetainsPrimaryCooldownAcrossTheNextPublication() {
        for(status in listOf(429,503)) {
            var primaryCalls=0;var fallbackCalls=0;val deadline=now.plusSeconds(3*86400)
            val request:(String)->ByteArray={ url->if(url.contains("open.er-api.com")){primaryCalls++;throw RemoteFailure(status,deadline)}else{fallbackCalls++;fallback.toByteArray()} }
            val client=FxClient(request,clock)
            assertEquals("Fawaz exchange-api",client.latest().provider)
            assertEquals("Fawaz exchange-api",client.latest().provider)
            assertEquals("A successful fallback must not reset primary Retry-After for $status",1,primaryCalls)
            assertEquals(2,fallbackCalls)
        }
    }
    @Test fun persistedCooldownPreservesCacheAndSerializesConcurrentRecovery()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="fx-provider-${UUID.randomUUID()}.db";System.loadLibrary("sqlcipher")
        val db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){17})).build()
        try {
            val repo=VaultRepository(db);repo.seed()
            val time=Instant.ofEpochMilli(System.currentTimeMillis()-3*86400000);val deadline=time.plusSeconds(7200)
            val old=FxSnapshot("old","Synthetic",time.minusSeconds(2*86400),time.minusSeconds(2*86400),null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50")))
            repo.saveFx(old);var calls=0
            val failing=FxClient({ url->calls++;if(url.contains("open.er-api.com"))throw RemoteFailure(429,deadline)else throw RemoteFailure(503) },Clock.fixed(time,ZoneOffset.UTC))
            repeat(3) { assertTrue(runCatching { refreshFx(repo,failing,time) }.isFailure) }
            assertEquals("Only one bounded primary/fallback pair before Retry-After",2,calls)
            assertEquals(old,repo.snapshot().latestFx());assertEquals(time.plusSeconds(1800).toEpochMilli().toString(),repo.dao.document("setting:fxRetryAfter")!!.payload)
            assertEquals(deadline.toEpochMilli().toString(),repo.dao.document("setting:fxPrimaryRetryAfter")!!.payload)
            calls=0;val later=time.plusSeconds(1801)
            val payload="""{"date":"${later.atZone(ZoneOffset.UTC).toLocalDate()}","usd":{"usd":1,"eur":0.9,"egp":49}}"""
            val recovered=FxClient({ url->check(!url.contains("open.er-api.com")){"Primary Retry-After has not elapsed"};calls++;payload.toByteArray() },Clock.fixed(later,ZoneOffset.UTC))
            coroutineScope { List(5) { async(Dispatchers.IO) { refreshFx(repo,recovered,later) } }.awaitAll() }
            assertEquals("Concurrent due refreshes must share the newly cached snapshot",1,calls)
            val s=repo.snapshot();assertEquals(2,s.fxSnapshots().size);assertEquals("Fawaz exchange-api",s.latestFx()!!.provider)
            assertNull(repo.dao.document("setting:fxRetryAfter"));assertTrue(s.entries.isEmpty())
            val day=later.plusSeconds(86400);val primaryDeadline=day.plusSeconds(3*86400)
            var primaryCalls=0;var fallbackCalls=0
            fun fallbackClient(time:Instant)=FxClient({ url->
                if(url.contains("open.er-api.com")){primaryCalls++;throw RemoteFailure(429,primaryDeadline)}
                fallbackCalls++
                """{"date":"${time.atZone(ZoneOffset.UTC).toLocalDate()}","usd":{"usd":1,"eur":0.8,"egp":49.9}}""".toByteArray()
            },Clock.fixed(time,ZoneOffset.UTC))
            refreshFx(repo,fallbackClient(day),day)
            assertEquals(primaryDeadline.toEpochMilli().toString(),repo.dao.document("setting:fxPrimaryRetryAfter")!!.payload)
            refreshFx(repo,fallbackClient(day.plusSeconds(86400)),day.plusSeconds(86400))
            assertEquals("A new client must reload primary cooldown after fallback publication",1,primaryCalls)
            assertEquals(2,fallbackCalls);assertEquals("Fawaz exchange-api",repo.snapshot().latestFx()!!.provider)
        }finally { db.close();context.deleteDatabase(name) }
    }
}
