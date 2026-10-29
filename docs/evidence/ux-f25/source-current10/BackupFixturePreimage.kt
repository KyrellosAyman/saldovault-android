package com.saldovault.app

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import android.util.Base64
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.saldovault.app.data.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Private crash-recovery preimage; never export this file as test evidence. */
class BackupFixturePreimage:TestRule {
    override fun apply(base:Statement,description:Description)=object:Statement() {
        override fun evaluate() {
            runBlocking { capture(description) }
            var failure:Throwable?=null
            try { base.evaluate() }catch(error:Throwable) { failure=error;throw error }
            finally {
                try { recoverPending() }catch(cleanup:Throwable) {
                    if(failure==null)throw cleanup else failure.addSuppressed(cleanup)
                }
            }
        }
    }
    fun ownWork(id:UUID) {
        val context=context();val journal=read(context)
        journal.getJSONArray("ownedWork").put(id.toString())
        write(context,journal)
    }
    companion object {
        private val ids=(listOf("language","theme","appLock","privacyScreen","backupAudio","backupEnabled","backupGeneration","backupLastError","backupLastSuccess","backupRetentionError","driveConnected").map { "setting:$it" }+"device:driveAccount").toSet()
        private val secretNames=listOf("backup-secret.v1","backup-secret.v1.bak","backup-secret.v1.new")
        private fun context():Context=InstrumentationRegistry.getInstrumentation().targetContext.also {
            check(Build.HARDWARE in listOf("ranchu","goldfish")&&it.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0) { "Requires a dedicated debug emulator" }
        }
        private fun file(context:Context)=File(context.noBackupFilesDir,"qa-backup-controls-preimage.json")
        private fun pending(context:Context)=listOf("",".bak",".new").any { File(file(context).path+it).exists() }
        private fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        private fun jobs(context:Context)=WorkManager.getInstance(context).getWorkInfosForUniqueWork("drive-backup").get(10,TimeUnit.SECONDS)
        private suspend fun startup(context:Context) { withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } } }
        private fun row(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
        private fun rows(journal:JSONObject):List<DocumentRow> {
            val rows=journal.getJSONArray("documents").objects().map { DocumentRow(it.getString("id"),it.getString("kind"),it.getString("payload"),it.getLong("updatedAt")) }
            check(rows.map { it.id }.distinct().size==rows.size)
            return rows
        }
        private fun workIds(journal:JSONObject,key:String)=journal.getJSONArray(key).let { array->(0 until array.length()).map { UUID.fromString(array.getString(it)) }.toSet() }
        private fun financialHash(repo:VaultRepository):String {
            val tables=JSONArray()
            for(table in listOf("accounts","entries","postings")) {
                val values=JSONArray()
                repo.db.openHelper.readableDatabase.query("SELECT * FROM $table ORDER BY id").use { cursor->
                    while(cursor.moveToNext())values.put(JSONArray((0 until cursor.columnCount).map { if(cursor.isNull(it))JSONObject.NULL else cursor.getString(it) }))
                    tables.put(JSONObject().put("table",table).put("columns",JSONArray(cursor.columnNames.toList())).put("rows",values))
                }
            }
            return hash(tables.toString().toByteArray(Charsets.UTF_8))
        }
        private fun write(context:Context,journal:JSONObject) {
            val body=journal.toString();val envelope=JSONObject().put("preimage",body).put("sha256",hash(body.toByteArray(Charsets.UTF_8)))
            val atomic=AtomicFile(file(context));val output=atomic.startWrite()
            try { output.write(envelope.toString().toByteArray(Charsets.UTF_8));atomic.finishWrite(output) }
            catch(error:Exception) { atomic.failWrite(output);throw error }
        }
        private fun read(context:Context):JSONObject {
            val envelope=JSONObject(String(AtomicFile(file(context)).readFully(),Charsets.UTF_8));val body=envelope.getString("preimage")
            check(hash(body.toByteArray(Charsets.UTF_8))==envelope.getString("sha256")) { "Damaged fixture preimage; preserved for inspection" }
            return JSONObject(body).also { check(it.getInt("schema")==1&&it.getString("package")==context.packageName) }
        }
        // External UI drivers recover explicitly after their separate process exits.
        internal suspend fun capture(description:Description) {
            val context=context()
            check(!pending(context)) { "Pending backup fixture preimage: run BackupFixtureRecoveryPhase first" }
            startup(context)
            val work=jobs(context);check(work.none { !it.state.isFinished }) { "Requires no active Drive schedule" }
            val repo=(context.applicationContext as VaultApp).repository
            repo.db.withTransaction {
                val journal=JSONObject().put("schema",1).put("package",context.packageName).put("test",description.displayName)
                    .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map(::row)))
                    .put("financialHash",financialHash(repo)).put("fingerprint",repo.fingerprint())
                    .put("workIds",JSONArray(work.map { it.id.toString() })).put("ownedWork",JSONArray())
                    .put("secrets",JSONArray(secretNames.map { name->val secret=File(context.noBackupFilesDir,name);if(secret.exists())Base64.encodeToString(secret.readBytes(),Base64.NO_WRAP)else JSONObject.NULL }))
                write(context,journal)
                check(read(context).toString()==journal.toString()) { "Fixture preimage did not round-trip" }
            }
        }
        /** Explicitly invoked after an interrupted run; it never writes financial rows. */
        fun recoverPending()=runBlocking {
            withContext(NonCancellable) {
                val context=context();check(pending(context)) { "No backup fixture preimage to recover" }
                val journal=read(context);startup(context)
                val repo=(context.applicationContext as VaultApp).repository;val original=rows(journal)
                suspend fun guard() {
                    check(financialHash(repo)==journal.getString("financialHash")) { "Financial rows changed; recovery refused" }
                    check(repo.dao.documents().filter { it.id !in ids }.sortedBy { it.id }==original.filter { it.id !in ids }.sortedBy { it.id }) { "Unrelated documents changed; recovery refused" }
                }
                repo.db.withTransaction { guard() }
                val prior=workIds(journal,"workIds");val owned=workIds(journal,"ownedWork")
                val current=jobs(context)
                // shortcut: REPLACE may prune finished history; use a separate scheduler DB if that history becomes an oracle.
                check(current.filter { it.id !in prior }.all { it.id in owned }) { "Unowned Drive work changed; recovery refused" }
                current.filter { it.id in owned&&it.id !in prior&&!it.state.isFinished }.forEach { WorkManager.getInstance(context).cancelWorkById(it.id).result.get(10,TimeUnit.SECONDS) }
                check(jobs(context).none { !it.state.isFinished }) { "Drive work still active; recovery refused" }
                repo.db.withTransaction {
                    guard()
                    for(id in ids)original.singleOrNull { it.id==id }?.let { repo.dao.document(it) }?:repo.dao.deleteDocument(id)
                }
                val secrets=journal.getJSONArray("secrets");check(secrets.length()==secretNames.size)
                for((index,name)in secretNames.withIndex()) {
                    val secret=File(context.noBackupFilesDir,name)
                    if(secrets.isNull(index))check(!secret.exists()||secret.delete()) { "Could not remove owned secret artifact" }
                    else {
                        val bytes=Base64.decode(secrets.getString(index),Base64.NO_WRAP)
                        try { FileOutputStream(secret).use { it.write(bytes);it.fd.sync() } }finally { bytes.fill(0) }
                    }
                }
                for((index,name)in secretNames.withIndex()) {
                    val secret=File(context.noBackupFilesDir,name)
                    check(if(secrets.isNull(index))!secret.exists()else secret.exists()&&Base64.encodeToString(secret.readBytes(),Base64.NO_WRAP)==secrets.getString(index)) { "Secret preimage was not restored" }
                }
                repo.db.withTransaction { guard();check(repo.fingerprint()==journal.getString("fingerprint")) { "Full fixture fingerprint was not restored" } }
                val finalWork=jobs(context)
                check(finalWork.filter { it.id !in prior }.all { it.id in owned&&it.state.isFinished }&&finalWork.none { !it.state.isFinished }) { "Drive work changed during recovery" }
                AtomicFile(file(context)).delete();check(!pending(context)) { "Could not retire fixture preimage" }
            }
        }
    }
}

/** Select this phase explicitly, before rerunning an interrupted BackupControlsTest. */
class BackupFixtureRecoveryPhase {
    @Test fun restorePendingBackupFixture() { BackupFixturePreimage.recoverPending() }
}
