package com.saldovault.app

import android.os.Build
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId

/** Explicit native-file-picker phase; only owned synthetic CSV fixtures are prepared here. */
class CsvImportPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun label():String {
        assertTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        return requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,24}").matches(it)) }
    }
    private fun report()=File(context.filesDir,"qa06-${label()}.json")
    private fun hash(text:String)=MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    private fun entriesHash(entries:List<JournalEntry>)=hash(entries.sortedBy { it.id }.map { it.copy(postings=it.postings.sortedWith(compareBy({ p->p.accountId },{ p->p.currency.name },{ p->p.signedMinor },{ p->p.categoryId?:"" }))) }.toString())
    @Test fun prepareNativeImportFiles():Unit=runBlocking {
        val output=report();assertFalse("Use a fresh synthetic fixture label",output.exists())
        val id="qa06-bank-${label()}";repo.seed();assertFalse(repo.snapshot().accounts.any { it.id==id })
        repo.setting("language","ar");repo.setting("theme","light");repo.setting("appLock","false");repo.setting("privacyScreen","false")
        repo.createAccount("CSV QA ${label()}",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,id)
        val date=LocalDate.now(ZoneId.of("Africa/Cairo")).minusDays(1)
        val rows="$date,EXPENSE,25,EGP,$id,food,CSV QA expense ${label()}\n$date,INCOME,100,EGP,$id,,CSV QA income ${label()}\n$date,REFUND,5,EGP,$id,food,CSV QA refund ${label()}\n"
        val texts=mapOf("valid" to TransactionCsv.template()+rows,"separate" to TransactionCsv.template()+rows.replace("CSV QA","Separate CSV QA"),"invalid" to TransactionCsv.template()+"$date,EXPENSE,-25,EGP,$id,food,Negative\n$date,EXPENSE,10,USD,$id,food,Wrong currency\n","header" to "amount,type\n25,EXPENSE\n")
        val files=JSONObject()
        for((kind,text)in texts) {
            val name="qa06-${label()}-$kind.csv";val f=File(context.filesDir,name);assertFalse(f.exists());f.writeText(text,Charsets.UTF_8)
            files.put(kind,JSONObject().put("name",name).put("sha256",hash(text)))
        }
        val before=repo.snapshot()
        val balances=JSONObject();before.accounts.forEach { balances.put(it.id,before.balance(it.id)) }
        output.writeText(JSONObject().put("account",id).put("files",files).put("oldEntries",JSONArray(before.entries.map { it.id })).put("oldEntriesHash",entriesHash(before.entries)).put("balances",balances).toString(2))
    }
    @Test fun rejectedPreviewNeverPostsMoney()=verify(0)
    @Test fun blockedSimilarImportKeepsFirstBatchOnly()=verify(1)
    @Test fun reviewedImportsAreExactAndRequireSeparatePaymentConsent()=verify(2)
    private fun verify(batches:Int):Unit=runBlocking { repo.db.withTransaction {
        val output=report();val r=JSONObject(output.readText());val s=repo.snapshot();val ids=r.getJSONArray("oldEntries");val oldIds=(0 until ids.length()).map(ids::getString).toSet()
        assertEquals(r.getString("oldEntriesHash"),entriesHash(s.entries.filter { it.id in oldIds }))
        val added=s.entries.filter { it.id !in oldIds };assertEquals(batches*3,added.size)
        val id=r.getString("account");val balances=r.getJSONObject("balances");assertEquals(balances.length(),s.accounts.size)
        val deltas=mapOf(id to 8000L*batches,"food:EGP" to 2000L*batches,"income:EGP" to -10000L*batches)
        assertEquals(0L,deltas.values.sum())
        s.accounts.forEach { assertEquals(balances.getLong(it.id)+(deltas[it.id]?:0L),s.balance(it.id)) }
        if(batches>0) {
            val expected=listOf("valid","separate").take(batches).flatMap { kind->
                val f=r.getJSONObject("files").getJSONObject(kind);val text=File(context.filesDir,f.getString("name")).readText(Charsets.UTF_8);assertEquals(f.getString("sha256"),hash(text))
                val parsed=TransactionCsv.parse(text,s.accounts.map { it.domain() },s.categoryRows(),LocalDate.now(ZoneId.of("Africa/Cairo")));assertTrue(parsed.issues.isEmpty());parsed.transactions
            }
            assertEquals(expected.map { it.key }.toSet(),added.map { it.idempotencyKey }.toSet())
            for(row in expected) {
                val e=added.single { it.idempotencyKey==row.key };assertEquals(row.kind,e.kind);assertEquals(row.note,e.note)
                assertEquals(if(row.kind==EntryKind.EXPENSE)-row.amount.minor else row.amount.minor,e.postings.single { it.accountId==id }.signedMinor)
            }
        }
        r.put(when(batches){0->"noImportPassed";1->"duplicateBlockedPassed";else->"confirmedImportPassed"},true);output.writeText(r.toString(2))
    } }
}
