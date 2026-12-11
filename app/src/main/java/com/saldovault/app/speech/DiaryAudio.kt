package com.saldovault.app.speech

import android.content.Context
import android.media.*
import android.util.AtomicFile
import androidx.room.withTransaction
import com.saldovault.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.time.Instant

object DiaryAudio {
    val lock=Mutex()
    @Volatile private var playback:Job?=null
    suspend fun stopPlayback(){playback?.cancelAndJoin()}
    fun path(context:Context,session:String,path:String):File {
        require(Regex("[a-f0-9-]{36}").matches(session))
        val file=File(path).canonicalFile
        require(file.path.startsWith(File(context.noBackupFilesDir,"voice/$session").canonicalPath+File.separator)) { "Invalid audio path" }
        return file
    }
    fun read(context:Context,row:DocumentRow):ByteArray {
        val j=JSONObject(row.payload);val bytes=DeviceSecrets(context).unseal(AtomicFile(path(context,j.getString("session"),j.getString("path"))).readFully())
        require(bytes.size in 2..288000&&bytes.size%2==0) { "Invalid audio window" }
        return bytes
    }
    suspend fun play(context:Context,repo:VaultRepository,session:String)=withContext(Dispatchers.IO) { lock.withLock {
        val rows=repo.dao.documentsByPrefix("voicechunk","chunk:$session:%").sortedBy { JSONObject(it.payload).getInt("sequence") }
        require(rows.isNotEmpty()) { "No original audio on this phone" }
        val manager=context.getSystemService(AudioManager::class.java)
        val job=currentCoroutineContext()[Job]!!
        val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener { if(it<0)job.cancel() }.build()
        require(manager.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { "Audio is in use by another app" }
        var owned:AudioTrack?=null
        try {
        val player=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(32000).build()
        owned=player;playback=job
            player.play()
            rows.forEach { row->
                ensureActive();val bytes=read(context,row)
                try {
                    val metadata=JSONObject(row.payload)
                    val overlap=metadata.optInt("overlapSamples",if(metadata.getInt("sequence")==0)0 else 16000)
                    require(overlap in 0 until bytes.size/2) { "Invalid audio window" }
                    var offset=overlap*2
                    while(offset<bytes.size){ensureActive();val n=player.write(bytes,offset,minOf(8000,bytes.size-offset),AudioTrack.WRITE_BLOCKING);require(n>0){"Audio playback failed"};offset+=n}
                }finally{bytes.fill(0)}
            }
            // Let the final bounded playback buffer drain before releasing it.
            delay(1000)
        }finally{playback=null;owned?.let { player->runCatching{player.stop()};player.release() };manager.abandonAudioFocusRequest(focus)}
    } }
    internal suspend fun discardVoiceNote(context:Context,repo:VaultRepository,session:String)=withContext(Dispatchers.IO) { lock.withLock {
        val paths=repo.db.withTransaction {
            val current=requireNotNull(repo.dao.document(session))
            val value=JSONObject(current.payload)
            require(value.optString("status")=="interrupted"&&value.optBoolean("reviewAudio")&&value.optString("transcript").isBlank())
            val rows=repo.dao.documentsByPrefix("voicechunk","chunk:$session:%")
            val files=rows.map { path(context,session,JSONObject(it.payload).getString("path")) }
            rows.forEach { repo.dao.deleteDocument(it.id) }
            repo.dao.deleteDocument(session)
            files
        }
        paths.forEach { file -> AtomicFile(file).delete();file.parentFile?.delete() }
    } }
    suspend fun remove(context:Context,repo:VaultRepository,session:String)=lock.withLock {
        repo.db.withTransaction {
            val voice=requireNotNull(repo.dao.document(session));val j=JSONObject(voice.payload)
            require(j.optString("status") !in setOf("recording","processing","interrupted")) { "Finish processing before removing original audio" }
            repo.dao.documentsByPrefix("voicechunk","chunk:$session:%").forEach { row->
                val p=JSONObject(row.payload);val file=path(context,session,p.getString("path"));if(file.exists())check(file.delete()) { "Audio file could not be removed" }
                repo.dao.deleteDocument(row.id)
            }
            repo.dao.document(voice.copy(payload=j.put("audioIncluded",false).put("audioRemovedAt",System.currentTimeMillis()).toString()))
        }
    }
    suspend fun prune(context:Context,repo:VaultRepository,days:Int) {
        require(days in 0..3650);if(days==0)return
        val cutoff=Instant.now().minusSeconds(days*86400L).toEpochMilli()
        repo.metadata(listOf("voice")).docs("voice").filter { val j=JSONObject(it.payload);j.optLong("startedAt",it.updatedAt)<cutoff&&j.optString("status") in setOf("ready","restored","partial") }.forEach { remove(context,repo,it.id) }
    }
}
