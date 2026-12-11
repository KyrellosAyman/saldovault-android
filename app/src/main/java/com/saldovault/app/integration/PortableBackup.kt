package com.saldovault.app.integration

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import android.util.AtomicFile
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.*

/** Private staging stores only encrypted files. Database replacement happens after full authentication. */
class PortableBackup(private val context:Context,private val repo:VaultRepository,private val beforeCommit:suspend()->Unit = {}) {
    suspend fun recoverStaging(cache:Map<File,StructStat> = emptyMap())=withContext(Dispatchers.IO) { DriveFiles.uploads.withLock { DiaryAudio.lock.withLock { repo.db.withTransaction {
        val base=context.noBackupFilesDir.canonicalFile
        val uuid="[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"
        val references=repo.dao.documentsOfKinds(listOf("voicechunk")).map { File(JSONObject(it.payload).getString("path")).canonicalPath }.toSet()
        val secrets=DeviceSecrets(context);val execution=currentCoroutineContext()
        if(cache.isNotEmpty()) {
            val cacheRoot=context.cacheDir.canonicalFile;val names=Regex("(?:portable|incoming|drive)-[0-9]{1,20}\\.svbackup")
            fun unchanged(file:File,before:StructStat)=runCatching {
                val now=Os.lstat(file.path)
                OsConstants.S_ISREG(before.st_mode)&&OsConstants.S_ISREG(now.st_mode)&&before.st_nlink==1L&&now.st_nlink==1L&&
                    before.st_dev==now.st_dev&&before.st_ino==now.st_ino&&before.st_size==now.st_size&&
                    before.st_mtim.tv_sec==now.st_mtim.tv_sec&&before.st_mtim.tv_nsec==now.st_mtim.tv_nsec
            }.getOrDefault(false)
            cache.forEach { (file,before)->
                execution.ensureActive()
                if(names.matches(file.name)&&file.absoluteFile.parentFile?.canonicalFile==cacheRoot&&before.st_size in 52L..FramedBackup.MAX_BYTES+4*1024*1024&&unchanged(file,before)) {
                    val prefix=runCatching { ByteArray(8).also { bytes->file.inputStream().use { DataInputStream(it).readFully(bytes) } } }.getOrNull()?:return@forEach
                    val minimum=FramedBackup.minimumEnvelopeBytes(prefix)
                        ?: if(prefix.contentEquals("SVBK0001".toByteArray(Charsets.US_ASCII)))52L else Long.MAX_VALUE
                    // A recognized temporary envelope is not an authenticated or user-owned backup.
                    if(before.st_size>=minimum&&unchanged(file,before)) { execution.ensureActive();check(file.delete()) { "Backup staging cleanup could not finish" } }
                }
            }
        }
        fun directory(file:File)=file.isDirectory&&!java.nio.file.Files.isSymbolicLink(file.toPath())
        fun remove(folder:File,pattern:Regex) {
            execution.ensureActive()
            if(!directory(folder))return
            val files=folder.listFiles()?:return
            if(files.size>20000||files.any { it.canonicalPath in references })return
            // Unknown contents and links are never evidence of disposable restore staging.
            if(!files.all { file->
                execution.ensureActive()
                if(!file.isFile||java.nio.file.Files.isSymbolicLink(file.toPath())||!pattern.matches(file.name)||file.length() !in 30L..288028L)false
                else runCatching {
                    val bytes=secrets.unseal(file.readBytes())
                    try { bytes.size in 2..288000&&bytes.size%2==0 }finally { bytes.fill(0) }
                }.getOrDefault(false)
            })return
            files.forEach { execution.ensureActive();it.delete() }
            folder.delete()
        }
        base.listFiles()?.filter { Regex("restore-$uuid").matches(it.name) }?.forEach { remove(it,Regex("$uuid\\.aes")) }
        val voice=File(base,"voice")
        if(directory(voice))voice.listFiles()?.filter { Regex(uuid).matches(it.name)&&directory(it) }?.forEach { session->
            session.listFiles()?.filter { Regex("restored-restore-$uuid").matches(it.name) }?.forEach { remove(it,Regex("(?:0|[1-9][0-9]{0,3}|1[0-9]{4})\\.pcm\\.aes")) }
        }
    } } } }
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    suspend fun create(password:CharArray,includeAudio:Boolean,accountProtected:Boolean=false):File {
        var owned:File?=null
        // The caller owns the archive only after the IO dispatcher returns successfully.
        try { return withContext(Dispatchers.IO) { DiaryAudio.lock.withLock {
        val file=File.createTempFile("portable-",".svbackup",context.cacheDir).also { owned=it }
            val (json,chunks)=repo.db.withTransaction {
                val s=repo.metadata(listOf("voice","voicechunk"))
                if(includeAudio)require(s.docs("voice").none { JSONObject(it.payload).optString("status") in setOf("recording","processing") }) { "Stop recording and processing before backing up original audio" }
                repo.exportJson() to if(includeAudio)s.docs("voicechunk")else emptyList()
            }
            val execution=currentCoroutineContext()
            try {
            require(chunks.size<=20000)
            require(json.size<=128*1024*1024) { "Ledger metadata exceeds the supported backup size" }
            file.outputStream().buffered().use { raw->(if(accountProtected)raw else FramedBackup.encrypt(raw,password)).use { encrypted->ZipOutputStream(encrypted).use { zip->
                fun put(name:String,bytes:ByteArray){zip.putNextEntry(ZipEntry(name));zip.write(bytes);zip.closeEntry()}
                put("data.json",json);json.fill(0)
                val manifest=JSONArray()
                val positions=mutableMapOf<String,Long>()
                chunks.sortedWith(compareBy<DocumentRow> { JSONObject(it.payload).getString("session") }.thenBy { JSONObject(it.payload).getInt("sequence") }).forEach { row->
                    execution.ensureActive()
                    val j=JSONObject(row.payload);val session=j.getString("session");val seq=j.getInt("sequence");require(seq in 0..19999)
                    val bytes=DiaryAudio.read(context,row)
                    try {
                        val overlap=if(seq==0)0 else 16000;val fresh=bytes.size/2-overlap
                        val start=positions.getOrDefault(session,0L)-overlap;require(start>=0&&fresh>0)
                        positions[session]=positions.getOrDefault(session,0L)+fresh
                        val name="audio/$session/$seq.pcm";put(name,bytes)
                        manifest.put(JSONObject().put("name",name).put("session",session).put("sequence",seq).put("status",j.getString("status")).put("transcript",j.optString("transcript")).put("size",bytes.size).put("sha256",sha(bytes)).put("startSample",start).put("newSamples",fresh).put("overlapSamples",overlap))
                    }finally{bytes.fill(0)}
                }
                AudioManifest.validate(manifest.objects().map { AudioWindow(it.getString("session"),it.getInt("sequence"),it.getInt("size"),it.getString("status"),it.getString("sha256")) })
                val manifestBytes=JSONObject().put("format",2).put("audio",manifest).toString().toByteArray()
                require(manifestBytes.size<=16*1024*1024) { "Audio manifest exceeds the supported backup size" }
                try { put("manifest.json",manifestBytes) }finally{manifestBytes.fill(0)}
            } } }
            }finally { json.fill(0) }
            currentCoroutineContext().ensureActive();file
        } } }catch(e:Exception){owned?.delete();throw e}finally{password.fill('\u0000')}
    }
    suspend fun restore(file:File,password:CharArray,expectedFingerprint:String?=null,privacy:BackupPrivacy?=null,accountProtected:Boolean=false) {
        try { withContext(Dispatchers.IO) { DiaryAudio.lock.withLock {
        val staged=mutableListOf<File>();val root=File(context.noBackupFilesDir,"restore-${UUID.randomUUID()}")
        val execution=currentCoroutineContext()
        var data:ByteArray?=null
        var committed=false
        try {
            check(root.mkdirs())
            val expected=expectedFingerprint?:repo.fingerprint()
            if(privacy!=null)repo.guardBackupPrivacy(privacy)
            require(repo.metadata(listOf("voice")).docs("voice").none { JSONObject(it.payload).optString("status") in setOf("recording","processing") }) { "Stop audio capture and processing before restoring" }
            val prefix=ByteArray(8);file.inputStream().use { DataInputStream(it).readFully(prefix) }
            if(!accountProtected&&!FramedBackup.isFormat(prefix)) {
                require(file.length()<=128*1024*1024+52);DriveBackup(repo).restore(file.readBytes(),password,expected,privacy);return@withLock
            }
            if(accountProtected)require(prefix.take(4)==listOf<Byte>(80,75,3,4)) { "Invalid backup envelope" }
            var manifest:JSONObject?=null;var total=0L
            val audio=mutableMapOf<String,Pair<File,String>>();val sizes=mutableMapOf<String,Int>();val seen=mutableSetOf<String>();val secrets=DeviceSecrets(context)
            file.inputStream().buffered().use { raw->(if(accountProtected)raw else FramedBackup.decrypt(raw,password)).use { plain->
                val zip=ZipInputStream(plain)
                while(true) {
                    execution.ensureActive()
                    val entry=zip.nextEntry
                    if(entry==null) { break }
                    require(seen.add(entry.name)&&!entry.isDirectory&&seen.size<=20002) { "Invalid or duplicate backup entry" }
                    val match=Regex("audio/([a-f0-9-]{36})/([0-9]{1,5})\\.pcm").matchEntire(entry.name)
                    val limit=when(entry.name){"data.json"->128*1024*1024;"manifest.json"->16*1024*1024;else->{require(match!=null);288000}}
                    val bytes=ByteArrayOutputStream().use { out->
                        val buffer=ByteArray(8192)
                        try { while(true) {
                            execution.ensureActive()
                            val n=zip.read(buffer)
                            if(n<0) { break }
                            require(out.size()+n<=limit)
                            total+=n
                            require(total<=FramedBackup.MAX_BYTES)
                            out.write(buffer,0,n)
                        } }finally { buffer.fill(0) }
                        out.toByteArray()
                    }
                    when(entry.name) {
                        "data.json"->data=bytes
                        "manifest.json"->try { manifest=JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
                        else->try {
                            require(bytes.size>=2&&bytes.size%2==0)
                            val output=File(root,UUID.randomUUID().toString()+".aes")
                            output.writeBytes(secrets.seal(bytes));audio[entry.name]=output to sha(bytes);sizes[entry.name]=bytes.size
                        }finally { bytes.fill(0) }
                    }
                    zip.closeEntry()
                }
                // ZIP may finish before the encrypted terminal frame; authenticate the complete stream.
                val drain=ByteArray(8192)
                try { while(plain.read(drain)>=0) { execution.ensureActive() } }finally { drain.fill(0) }
                zip.close()
            } }
            val m=requireNotNull(manifest);require(m.getInt("format")==2)
            val items=m.getJSONArray("audio").objects()
            AudioManifest.validate(items.map { AudioWindow(it.getString("session"),it.getInt("sequence"),it.getInt("size"),it.getString("status"),it.getString("sha256")) })
            require(items.map { it.getString("name") }.toSet()==audio.keys&&items.map { it.getString("name") }.distinct().size==items.size)
            val payload=requireNotNull(data);val j=JSONObject(String(payload,Charsets.UTF_8));val voices=j.getJSONArray("documents").objects().filter { it.getString("kind")=="voice" }.map { it.getString("id") }.toSet()
            val restoredPositions=mutableMapOf<String,Long>()
            val chunks=items.sortedWith(compareBy<JSONObject> { it.getString("session") }.thenBy { it.getInt("sequence") }).map { item->
                execution.ensureActive()
                val session=item.getString("session");val seq=item.getInt("sequence");val name="audio/$session/$seq.pcm";require(name==item.getString("name")&&session in voices&&seq in 0..19999)
                val overlap=if(seq==0)0 else 16000;val fresh=item.getInt("size")/2-overlap
                val start=restoredPositions.getOrDefault(session,0L)-overlap
                restoredPositions[session]=restoredPositions.getOrDefault(session,0L)+fresh
                val timing=listOf("startSample","newSamples","overlapSamples").count { item.has(it) }
                require(timing==0||timing==3&&item.getLong("startSample")==start&&item.getInt("newSamples")==fresh&&item.getInt("overlapSamples")==overlap) { "Invalid original-audio timeline" }
                val (source,hash)=audio.getValue(name);require(hash==item.getString("sha256")&&sizes[name]==item.getInt("size"));require(item.getString("status") in setOf("done","queued"))
                val folder=File(context.noBackupFilesDir,"voice/$session/restored-${root.name}").apply { check(mkdirs()||isDirectory) };if(folder !in staged)staged+=folder
                val target=File(folder,"$seq.pcm.aes");check(source.renameTo(target))
                DocumentRow("chunk:$session:$seq","voicechunk",JSONObject().put("session",session).put("sequence",seq).put("path",target.absolutePath).put("status",item.getString("status")).put("transcript",item.optString("transcript")).put("startSample",start).put("newSamples",fresh).put("overlapSamples",overlap).toString())
            }
            beforeCommit()
            execution.ensureActive()
            // Cancellation before SQLite commits rolls back writes. Once it commits, retain the files it owns.
            withContext(NonCancellable) { repo.db.withTransaction {
                execution.ensureActive()
                if(privacy!=null)repo.guardBackupPrivacy(privacy)
                repo.restoreJson(payload,expected,checkActive=execution::ensureActive)
                chunks.forEach { execution.ensureActive();repo.dao.document(it) }
                val chunksBySession=chunks.groupBy { JSONObject(it.payload).getString("session") }
                repo.metadata(listOf("voice")).docs("voice").forEach { row->
                    execution.ensureActive()
                    val voice=JSONObject(row.payload);val own=chunksBySession[row.id].orEmpty()
                    val pending=own.any { JSONObject(it.payload).getString("status")!="done" }
                    repo.dao.document(row.copy(payload=voice.put("audioIncluded",own.isNotEmpty()).put("status",if(pending)"interrupted"else"restored").toString()))
                }
                repo.setting("backupEnabled","false");repo.setting("driveConnected","false");repo.setting("appLock","false");repo.setting("backupLastError",restoreCompleteMessage(repo.metadata(listOf("setting")).setting("language","en")=="ar"))
                execution.ensureActive()
            };committed=true }
        }catch(e:Exception) {
            if(e !is kotlinx.coroutines.CancellationException&&backupAuthenticationFailed(e))throw BackupUnlockFailure(e)
            throw e
        }finally {
            data?.fill(0);password.fill('\u0000');root.deleteRecursively();if(!committed)staged.forEach { it.deleteRecursively() }
        }
        } } }finally { password.fill('\u0000') }
    }
}
