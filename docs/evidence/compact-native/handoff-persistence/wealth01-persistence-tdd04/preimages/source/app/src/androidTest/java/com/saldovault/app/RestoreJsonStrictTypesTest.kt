package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DocumentRow
import com.saldovault.app.data.JsonCodec
import com.saldovault.app.data.VaultDatabase
import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.fingerprint
import com.saldovault.core.AccountType
import com.saldovault.core.Currency
import com.saldovault.core.FxSnapshot
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Private unexecuted proposal: every test owns only its UUID encrypted database. */
@RunWith(AndroidJUnit4::class)
class RestoreJsonStrictTypesTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="wealth-json-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private fun quote():FxSnapshot {
        val at=Instant.parse("2026-08-15T09:00:00Z")
        return FxSnapshot("fx:strict-decimal","Synthetic decimal quotes",at,at.plusSeconds(1),at.plusSeconds(86400),
            mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("0.925"),Currency.EGP to BigDecimal("50.125")))
    }

    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(ByteArray(32){71})).build()
        repo=VaultRepository(db)
        repo.seed()
        repo.createAccount("Synthetic strict bank",Currency.EGP,AccountType.ASSET,1,null,null,"strict-bank")
        repo.saveFx(quote())
        repo.dao.document(DocumentRow("strict-sentinel","strictFixture","keep",1234))
    }

    @After fun cleanup() {
        try { if(::db.isInitialized)db.close() }
        finally {
            context.deleteDatabase(name)
            for(suffix in listOf("","-wal","-shm","-journal"))assertFalse(context.getDatabasePath(name+suffix).exists())
        }
    }

    private suspend fun backup()=JSONObject(String(repo.exportJson(),Charsets.UTF_8))
    private fun bank(j:JSONObject)=j.getJSONArray("accounts").let { a->
        (0 until a.length()).map(a::getJSONObject).single { it.getString("id")=="strict-bank" }
    }
    private fun sentinel(j:JSONObject)=j.getJSONArray("documents").let { a->
        (0 until a.length()).map(a::getJSONObject).single { it.getString("id")=="strict-sentinel" }
    }

    private fun change(target:JSONObject,key:String,value:Any) {
        val previous=target.get(key)
        val neighbors=JSONObject(target.toString()).also { it.remove(key) }.toString()
        assertNotEquals("Mutation must change its target value or JSON type",previous,value)
        target.put(key,value)
        assertEquals(value,target.get(key))
        assertEquals("Mutation changed a neighboring field",neighbors,JSONObject(target.toString()).also { it.remove(key) }.toString())
    }

    private suspend fun rawRows()=Triple(repo.dao.accounts().sortedBy { it.id },
        repo.dao.entries().map { it.copy(postings=it.postings.sortedBy { p->p.id }) }.sortedBy { it.entry.id },
        repo.dao.documents().sortedBy { it.id })

    private suspend fun rejects(raw:String) {
        val before=repo.snapshot()
        val rawBefore=rawRows()
        val fingerprint=repo.fingerprint()
        val failure=runCatching { repo.restoreJson(raw.toByteArray(Charsets.UTF_8)) }.exceptionOrNull()
        assertTrue("Rejected restore changed rows or timestamps",before==repo.snapshot())
        assertTrue("Rejected restore changed raw rows or posting identities",rawBefore==rawRows())
        assertEquals("Rejected restore changed the complete isolated wallet",fingerprint,repo.fingerprint())
        assertTrue("Malformed raw JSON was accepted",failure is Exception)
    }

    @Test fun fractionalMoneyCannotBecomeAnIntegerBeforeValidation()=runBlocking {
        val j=backup()
        val postings=j.getJSONArray("entries").getJSONObject(0).getJSONArray("postings")
        change(postings.getJSONObject(0),"minor",1.5)
        change(postings.getJSONObject(1),"minor",-1.5)
        rejects(j.toString())
    }

    @Test fun numericStringMoneyCannotBecomeAnIntegerBeforeValidation()=runBlocking {
        val j=backup()
        val postings=j.getJSONArray("entries").getJSONObject(0).getJSONArray("postings")
        change(postings.getJSONObject(0),"minor","1")
        change(postings.getJSONObject(1),"minor","-1")
        rejects(j.toString())
    }

    @Test fun oversizedMoneyCannotSaturateToLongLimitsBeforeValidation()=runBlocking {
        val j=backup()
        val postings=j.getJSONArray("entries").getJSONObject(0).getJSONArray("postings")
        change(postings.getJSONObject(0),"minor","OVER_POS")
        change(postings.getJSONObject(1),"minor","OVER_NEG")
        assertEquals(1,Regex(Regex.escape("\"OVER_POS\"")).findAll(j.toString()).count())
        assertEquals(1,Regex(Regex.escape("\"OVER_NEG\"")).findAll(j.toString()).count())
        val wire=j.toString().replace("\"OVER_POS\"","9223372036854775808")
            .replace("\"OVER_NEG\"","-9223372036854775807")
        assertEquals(1,Regex("9223372036854775808").findAll(wire).count())
        assertEquals(1,Regex("-9223372036854775807").findAll(wire).count())
        assertFalse(wire.contains("OVER_POS")||wire.contains("OVER_NEG"))
        rejects(wire)
    }

    @Test fun fractionalJournalTimeIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(it.getJSONArray("entries").getJSONObject(0),"at",1.5) }.toString())
    }

    @Test fun numericStringJournalTimeIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(it.getJSONArray("entries").getJSONObject(0),"at","1") }.toString())
    }

    @Test fun stringArchivedFlagIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(bank(it),"archived","false") }.toString())
    }

    @Test fun numericAccountNameIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(bank(it),"name",123) }.toString())
    }

    @Test fun numericDocumentPayloadIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(sentinel(it),"payload",123) }.toString())
    }

    @Test fun stringDocumentTimestampIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(sentinel(it),"updatedAt","1234") }.toString())
    }

    @Test fun stringSchemaVersionIsRejectedBeforeClears()=runBlocking {
        rejects(backup().also { change(it,"schema","1") }.toString())
    }

    @Test fun writerProducedSchemaOneBackupRemainsSupported()=runBlocking {
        val before=rawRows()
        repo.restoreJson(repo.exportJson())
        val after=rawRows()
        assertEquals(before.first,after.first)
        assertEquals(before.second,after.second)
        assertEquals(before.third,after.third.filter { it.kind!="device" })
        assertEquals(listOf(quote()),repo.snapshot().fxSnapshots())
        val saved=JsonCodec.fx(repo.snapshot().fxSnapshots().single()).getJSONObject("quotes")
        assertTrue(saved.get("EGP") is String)
        assertEquals("50.125",saved.getString("EGP"))
        assertEquals("0.925",saved.getString("EUR"))
    }
}
