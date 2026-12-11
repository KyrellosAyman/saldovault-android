package com.saldovault.app.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import com.saldovault.core.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

@Entity(tableName="accounts")
data class AccountRow(@PrimaryKey val id:String,val name:String,val currency:String,val type:String,val archived:Boolean=false) {
    fun domain()=Account(id,name,Currency.valueOf(currency),AccountType.valueOf(type),archived)
}
@Entity(tableName="entries",indices=[Index(value=["idempotencyKey"],unique=true),Index("occurredAt")])
data class EntryRow(@PrimaryKey val id:String,val idempotencyKey:String,val kind:String,val occurredAt:Long,val note:String,val fxId:String?,val evidenceId:String?,val reversesId:String?=null)
@Entity(tableName="postings",foreignKeys=[ForeignKey(entity=EntryRow::class,parentColumns=["id"],childColumns=["entryId"],onDelete=ForeignKey.CASCADE),ForeignKey(entity=AccountRow::class,parentColumns=["id"],childColumns=["accountId"],onDelete=ForeignKey.NO_ACTION)],indices=[Index("entryId"),Index("accountId")])
data class PostingRow(@PrimaryKey val id:String,val entryId:String,val accountId:String,val signedMinor:Long,val currency:String,val categoryId:String?)
data class BalanceChunk(val whole:Long,val remainder:Long)
data class IndexedEntry(val position:Long,@Embedded val entry:EntryRow)
data class IndexedPosting(val position:Long,@Embedded val posting:PostingRow)
data class JournalPosition(val entryCount:Long,val lastRowId:Long?)
@Entity(tableName="documents",indices=[Index("kind")])
data class DocumentRow(@PrimaryKey val id:String,val kind:String,val payload:String,val updatedAt:Long=System.currentTimeMillis())
data class EntryWithPostings(@Embedded val entry:EntryRow,@Relation(parentColumn="id",entityColumn="entryId") val postings:List<PostingRow>) {
    fun domain()=JournalEntry(entry.id,entry.idempotencyKey,EntryKind.valueOf(entry.kind),Instant.ofEpochMilli(entry.occurredAt),entry.note,postings.map { Posting(it.accountId,it.signedMinor,Currency.valueOf(it.currency),it.categoryId) },entry.fxId,entry.evidenceId,entry.reversesId)
}
@Dao
interface VaultDao {
    @Query("SELECT * FROM accounts ORDER BY name") fun observeAccounts():Flow<List<AccountRow>>
    @Query("SELECT * FROM documents WHERE kind NOT IN ('categoryasset','source','voicechunk','transcriptRevision','categoryRevision','statementRevision','budgetRevision','planRevision','captureLearning')") fun observeDocuments():Flow<List<DocumentRow>>
    @Query("SELECT EXISTS(SELECT 1 FROM documents WHERE kind='voicechunk' AND id LIKE :prefix)") fun observeAudioExists(prefix:String):Flow<Boolean>
    @Query("SELECT * FROM accounts") suspend fun accounts():List<AccountRow>
    @Transaction @Query("SELECT * FROM entries ORDER BY occurredAt DESC, rowid DESC") suspend fun entries():List<EntryWithPostings>
    @Transaction @Query("SELECT * FROM entries WHERE rowid>:afterRowId ORDER BY rowid DESC")
    suspend fun entriesAfter(afterRowId:Long):List<EntryWithPostings>
    @Query("SELECT (SELECT COUNT(*) FROM entries) AS entryCount, (SELECT MAX(rowid) FROM entries) AS lastRowId")
    suspend fun journalPosition():JournalPosition
    @Query("SELECT rowid AS position,* FROM entries WHERE rowid>=:startRowId ORDER BY rowid LIMIT 2048")
    suspend fun entryPage(startRowId:Long):List<IndexedEntry>
    @Query("SELECT rowid AS position,* FROM postings WHERE rowid>=:startRowId ORDER BY rowid LIMIT 2048")
    suspend fun postingPage(startRowId:Long):List<IndexedPosting>
    @Query("SELECT e.id FROM entries e WHERE e.id NOT IN (SELECT reversesId FROM entries WHERE reversesId IS NOT NULL)") suspend fun activeEntryIds():List<String>
    @Query("SELECT id FROM entries WHERE id IN (:ids) AND id NOT IN (SELECT reversesId FROM entries WHERE reversesId IS NOT NULL)") suspend fun activeEntryIdsAmong(ids:List<String>):List<String>
    @Transaction @Query("SELECT e.* FROM entries e WHERE e.occurredAt BETWEEN :from AND :until AND (e.kind=:kind OR (:kind IN ('EXPENSE','INCOME') AND e.kind IN ('TRANSFER','INSTALLMENT'))) AND e.id IN (SELECT entryId FROM postings WHERE accountId=:account) AND e.id NOT IN (SELECT reversesId FROM entries WHERE reversesId IS NOT NULL) ORDER BY e.occurredAt DESC") suspend fun activePayments(account:String,kind:String,from:Long,until:Long):List<EntryWithPostings>
    @Transaction @Query("SELECT e.* FROM entries e WHERE e.occurredAt BETWEEN :from AND :until AND e.kind IN ('EXPENSE','INCOME','REFUND','TRANSFER','INSTALLMENT') AND e.id NOT IN (SELECT reversesId FROM entries WHERE reversesId IS NOT NULL)") suspend fun activeImportCandidates(from:Long,until:Long):List<EntryWithPostings>
    @Query("SELECT signedMinor FROM postings WHERE accountId=:account") suspend fun accountAmounts(account:String):List<Long>
    // Each rowid bucket has fewer than 8192 rows, even for negative rowids.
    // Each integer sum stays in range even when a posting occupies a full signed Long.
    @Query("SELECT SUM(signedMinor / 1000000000) AS whole, SUM(signedMinor % 1000000000) AS remainder FROM postings WHERE accountId=:account GROUP BY rowid / 4096")
    suspend fun balanceChunks(account:String):List<BalanceChunk>
    @Query("""
        SELECT SUM(p.signedMinor / 1000000000) AS whole, SUM(p.signedMinor % 1000000000) AS remainder
        FROM postings p JOIN entries e ON e.id=p.entryId
        WHERE p.accountId=:account AND e.occurredAt<=:through
        GROUP BY p.rowid / 4096
    """)
    suspend fun datedBalanceChunks(account:String,through:Long):List<BalanceChunk>
    @Query("SELECT * FROM documents") suspend fun documents():List<DocumentRow>
    @Query("SELECT * FROM documents WHERE kind=:kind AND id LIKE :prefix") suspend fun documentsByPrefix(kind:String,prefix:String):List<DocumentRow>
    @Query("SELECT * FROM documents WHERE kind IN (:kinds)") suspend fun documentsOfKinds(kinds:List<String>):List<DocumentRow>
    @Query("SELECT * FROM documents WHERE id=:id") suspend fun document(id:String):DocumentRow?
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun account(row:AccountRow)
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun insertAccounts(rows:List<AccountRow>)
    @Update suspend fun updateAccount(row:AccountRow)
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun entry(row:EntryRow)
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun insertEntries(rows:List<EntryRow>)
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun postings(rows:List<PostingRow>)
    @Upsert suspend fun upsertDocument(row:DocumentRow)
    @Insert(onConflict=OnConflictStrategy.ABORT) suspend fun insertDocuments(rows:List<DocumentRow>)
    @Transaction suspend fun document(row:DocumentRow) {
        val previous=document(row.id)
        require(previous==null||previous.kind==row.kind) { "Document identity conflicts with existing data" }
        upsertDocument(row)
    }
    @Query("SELECT * FROM entries WHERE idempotencyKey=:key") suspend fun entryByKey(key:String):EntryRow?
    @Transaction @Query("SELECT * FROM entries WHERE idempotencyKey=:key") suspend fun entryWithPostingsByKey(key:String):EntryWithPostings?
    @Query("SELECT * FROM entries WHERE id=:id") suspend fun entryById(id:String):EntryRow?
    @Query("SELECT EXISTS(SELECT 1 FROM entries WHERE evidenceId=:evidence)") suspend fun hasPostedEvidence(evidence:String):Boolean
    @Query("SELECT COUNT(*) FROM entries WHERE idempotencyKey=:key") suspend fun countKey(key:String):Int
    @Query("SELECT idempotencyKey FROM entries WHERE idempotencyKey IN (:keys)") suspend fun existingKeys(keys:List<String>):List<String>
    @Query("DELETE FROM entries WHERE id=:id") suspend fun deleteEntry(id:String)
    @Query("DELETE FROM accounts WHERE id=:id") suspend fun deleteAccount(id:String)
    @Query("DELETE FROM documents WHERE id=:id") suspend fun deleteDocument(id:String)
    @Query("DELETE FROM postings") suspend fun clearPostings()
    @Query("DELETE FROM entries") suspend fun clearEntries()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM documents") suspend fun clearDocuments()
}
@Database(entities=[AccountRow::class,EntryRow::class,PostingRow::class,DocumentRow::class],version=1,exportSchema=true)
abstract class VaultDatabase:RoomDatabase() {
    abstract fun dao():VaultDao
    companion object {
        fun open(context:Context):VaultDatabase {
            System.loadLibrary("sqlcipher")
            val secret=DeviceSecrets(context).databaseKey()
            return Room.databaseBuilder(context,VaultDatabase::class.java,"saldovault.db")
                .openHelperFactory(SupportOpenHelperFactory(secret))
                .addCallback(object:Callback() {
                    override fun onOpen(db:androidx.sqlite.db.SupportSQLiteDatabase) {
                        // SQLCipher defaults to NORMAL, which can lose committed money on power loss.
                        db.execSQL("PRAGMA synchronous=FULL")
                    }
                }).build()
        }
    }
}

object JsonCodec {
    fun readInstrument(j:JSONObject):Instrument {
        require(j.keys().asSequence().all { it in listOf("account","method","suffix","aliases") }) { "Use short nicknames, without card numbers, PINs or passwords." }
        return Instrument(j.getString("account"),PaymentMethod.valueOf(j.getString("method")),j.optional("suffix")?.let(Digits::normalize),if(j.has("aliases")&&!j.isNull("aliases"))j.getJSONArray("aliases").let { a->(0 until a.length()).map(a::getString) }else emptyList())
    }
    fun entry(e:JournalEntry)=JSONObject().put("id",e.id).put("key",e.idempotencyKey).put("kind",e.kind.name).put("at",e.occurredAt.toEpochMilli()).put("note",e.note).put("fx",e.fxSnapshotId).put("evidence",e.evidenceId).put("reverses",e.reversesId)
        .put("postings",JSONArray(e.postings.map { JSONObject().put("account",it.accountId).put("minor",it.signedMinor).put("currency",it.currency.name).put("category",it.categoryId) }))
    fun readEntry(j:JSONObject)=JournalEntry(j.strictString("id"),j.strictString("key"),EntryKind.valueOf(j.strictString("kind")),Instant.ofEpochMilli(j.strictLong("at")),j.strictString("note"),j.getJSONArray("postings").objects().map { Posting(it.strictString("account"),it.strictLong("minor"),Currency.valueOf(it.strictString("currency")),it.strictOptionalString("category")) },j.strictOptionalString("fx"),j.strictOptionalString("evidence"),j.strictOptionalString("reverses"))
    fun fx(f:FxSnapshot)=JSONObject().put("id",f.id).put("provider",f.provider).put("effective",f.effectiveAt.toEpochMilli()).put("fetched",f.fetchedAt.toEpochMilli()).put("next",f.nextUpdateAt?.toEpochMilli()).put("quotes",JSONObject(f.perUsd.mapKeys { it.key.name }.mapValues { it.value.toPlainString() }))
    fun readFx(j:JSONObject)=FxSnapshot(j.strictString("id"),j.strictString("provider"),Instant.ofEpochMilli(j.strictLong("effective")),Instant.ofEpochMilli(j.strictLong("fetched")),if(j.has("next")&&!j.isNull("next"))Instant.ofEpochMilli(j.strictLong("next"))else null,Currency.entries.associateWith { j.getJSONObject("quotes").strictString(it.name).toBigDecimal() })
}
internal fun JSONObject.strictString(key:String):String=get(key) as String
internal fun JSONObject.strictOptionalString(key:String):String?=if(has(key)&&!isNull(key))strictString(key) else null
internal fun JSONObject.strictLong(key:String):Long=when(val value=get(key)) {
    is Int->value.toLong()
    is Long->value
    else->throw IllegalArgumentException("Expected an integer JSON number for $key")
}
fun JSONObject.optional(key:String):String?=if(has(key)&&!isNull(key))getString(key) else null
fun JSONArray.objects():List<JSONObject> = (0 until length()).map { getJSONObject(it) }
