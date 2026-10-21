package com.saldovault.app.speech

import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.os.IBinder
import android.os.PowerManager
import android.util.AtomicFile
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import com.saldovault.app.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.TranscriptJoiner
import com.saldovault.core.SpeechWindows
import com.saldovault.core.AudioSlice
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.UUID

/** Foreground capture with encrypted, durable overlapping windows and resumable processing. */
class DiaryService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var recording=false
    @Volatile private var captureFinished=false
    private var audio:AudioRecord?=null
    private var session:String?=null
    private var wake:PowerManager.WakeLock?=null
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="stop") {
            recording=false
            runCatching { audio?.stop() }
            if(session==null)stopSelf()
            return START_NOT_STICKY
        }
        if(session!=null)return START_NOT_STICKY
        if(intent?.action !in listOf("start","resume")){stopSelf();return START_NOT_STICKY}
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY}
        val resume=intent?.action=="resume"
        val id=if(resume)intent?.getStringExtra("session")?:run { stopSelf();return START_NOT_STICKY }else UUID.randomUUID().toString()
        if(!Regex("[a-f0-9-]{36}").matches(id)){stopSelf();return START_NOT_STICKY}
        session=id;recording=!resume;captureFinished=resume
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("voice","Voice diary / اليومية الصوتية",NotificationManager.IMPORTANCE_LOW))
        val pending=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,2,Intent(this,DiaryService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
        startForeground(500,NotificationCompat.Builder(this,"voice").setSmallIcon(R.drawable.ic_vault).setContentTitle("SaldoVault · local voice diary").setContentText(if(resume)"Processing saved audio on this phone"else"Recording on this phone · tap Stop when finished").setContentIntent(pending).addAction(0,"Stop / إيقاف",stop).setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build())
        wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SaldoVault:diary")
        keepAwake()
        scope.launch {
            try { if(resume)process(id)else record(id) }
            finally { wake?.takeIf { it.isHeld }?.release();wake=null;withContext(Dispatchers.Main){session=null;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(startId)} }
        }
        return START_NOT_STICKY
    }
    private fun keepAwake(){wake?.let { if(!it.isHeld)it.acquire(10*60*1000L) }}
    private suspend fun record(id:String) {
        val repo=(application as VaultApp).repository
        val dir=File(noBackupFilesDir,"voice/$id").apply { check(mkdirs()||isDirectory) }
        val secrets=DeviceSecrets(this);var sequence=0
        val windows=SpeechWindows();val frame=ShortArray(512);val floats=FloatArray(512);var pending=0
        var vad=0L
        repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","recording").put("startedAt",System.currentTimeMillis()).put("transcript","").toString()))
        suspend fun save(slice:AudioSlice) {
            val bytes=ByteBuffer.allocate(slice.samples.size*2).order(ByteOrder.LITTLE_ENDIAN)
            slice.samples.forEach(bytes::putShort)
            val file=AtomicFile(File(dir,"${sequence.toString().padStart(8,'0')}.pcm.aes"));val out=file.startWrite()
            val raw=bytes.array()
            try { out.write(secrets.seal(raw));file.finishWrite(out) }
            catch(e:Exception){file.failWrite(out);throw e}
            finally{raw.fill(0);slice.samples.fill(0)}
            repo.dao.document(DocumentRow("chunk:$id:$sequence","voicechunk",JSONObject().put("session",id).put("sequence",sequence).put("path",file.baseFile.absolutePath).put("status","queued").put("startSample",slice.startSample).put("newSamples",slice.newSamples).put("overlapSamples",slice.overlapSamples).toString()))
            sequence++
        }
        // Failure of boundary detection falls back to fixed windows; it never discards audio.
        runCatching { vad=WhisperNative.vadOpen(BoundaryModel.ensure(this).absolutePath) }
        val processing=scope.launch { process(id) }
        try {
            DiaryAudio.stopPlayback()
            if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)throw SecurityException("Microphone permission was revoked")
            val min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
            require(min>0)
            val recorder=AudioRecord(MediaRecorder.AudioSource.MIC,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(min,64000))
            audio=recorder;require(recorder.state==AudioRecord.STATE_INITIALIZED);recorder.startRecording()
            var useVad=vad!=0L
            while(recording) {
                keepAwake()
                while(recording&&pending<frame.size) {
                    val n=recorder.read(frame,pending,frame.size-pending)
                    if(n<0){if(!recording)break else error("Microphone capture interrupted")}
                    if(n==0)delay(10)else pending+=n
                }
                if(pending<frame.size)break
                var speech=true
                if(useVad) {
                    for(i in frame.indices)floats[i]=frame[i]/32768f
                    val probability=WhisperNative.speechProbability(vad,floats)
                    if(probability.isFinite()&&probability in 0f..1f)speech=probability>=0.5f else useVad=false
                }
                val slice=windows.accept(frame,speech);pending=0
                if(slice!=null)save(slice)
            }
        }catch(e:CancellationException){throw e}
        catch(e:Exception){val row=requireNotNull(repo.dao.document(id));repo.dao.document(row.copy(payload=JSONObject(row.payload).put("error",e.message?:"Audio capture failed").toString()))}
        finally {
            recording=false;audio?.release();audio=null
            try { windows.finish(frame.copyOf(pending))?.let { save(it) } }
            catch(e:Exception){val row=repo.dao.document(id);if(row!=null)repo.dao.document(row.copy(payload=JSONObject(row.payload).put("error",e.message?:"Final audio could not be saved").toString()))}
            finally { frame.fill(0);floats.fill(0f);if(vad!=0L)WhisperNative.vadClose(vad);captureFinished=true }
            processing.join()
        }
    }
    private suspend fun process(id:String) {
        val repo=(application as VaultApp).repository;val secrets=DeviceSecrets(this)
        var handle=0L
        try {
            val profile=SpeechModel.valueOf(repo.metadata(listOf("setting")).setting("speechModel","ACCURATE"));val model=File(noBackupFilesDir,"models/${profile.fileName}");require(model.exists()){ "Speech model is not installed" }
            handle=WhisperNative.open(model.absolutePath);require(handle!=0L){"Speech model could not be loaded"}
            var transcript=JSONObject(repo.dao.document(id)?.payload?:"{}").optString("transcript")
            while(true) {
                keepAwake()
                val queued=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").filter { JSONObject(it.payload).optString("status")!="done" }.minByOrNull { JSONObject(it.payload).getInt("sequence") }
                if(queued==null){if(captureFinished)break;delay(250);continue}
                val j=JSONObject(queued.payload)
                val file=File(j.getString("path")).canonicalFile
                require(file.path.startsWith(File(noBackupFilesDir,"voice/$id").canonicalPath+File.separator)){"Invalid saved audio path"}
                val bytes=secrets.unseal(AtomicFile(file).readFully())
                val buffer=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val pcm=FloatArray(bytes.size/2){buffer.short/32768f}
                val result=try { requireNotNull(WhisperNative.transcribe(handle,pcm,minOf(4,Runtime.getRuntime().availableProcessors()))){"Local transcription failed"} }finally { bytes.fill(0);pcm.fill(0f) }
                val text=String(result,Charsets.UTF_8).trim();result.fill(0)
                transcript=TranscriptJoiner.append(transcript,text)
                // A crash can commit the chunk, transcript and extracted draft only together.
                repo.db.withTransaction {
                    val voice=JSONObject(requireNotNull(repo.dao.document(id)).payload).put("status",if(recording)"recording"else"processing").put("transcript",transcript)
                    repo.dao.document(queued.copy(payload=j.put("status","done").put("transcript",text).toString()))
                    repo.dao.document(DocumentRow(id,"voice",voice.toString()))
                    CaptureService(repo).ingest(transcript,"voice:$id",replaceDraft=true,provisional=true,occurredAt=Instant.ofEpochMilli(voice.optLong("startedAt",System.currentTimeMillis())))
                }
            }
            repo.db.withTransaction {
                val j=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                j.put("status",if(j.has("error"))"partial"else"ready")
                CaptureService(repo).ingest(transcript,"voice:$id",replaceDraft=true,provisional=false,occurredAt=Instant.ofEpochMilli(j.optLong("startedAt",System.currentTimeMillis())))
                repo.dao.document(DocumentRow(id,"voice",j.toString()))
            }
        }catch(e:CancellationException){throw e}
        catch(e:Exception){recording=false;runCatching { audio?.stop() };val j=JSONObject(repo.dao.document(id)?.payload?:"{}");j.put("status","interrupted").put("error",e.message?:"Transcription interrupted");repo.dao.document(DocumentRow(id,"voice",j.toString()))}
        finally { if(handle!=0L)WhisperNative.close(handle) }
    }
    override fun onDestroy(){recording=false;runCatching { audio?.stop() };wake?.takeIf { it.isHeld }?.release();scope.cancel();super.onDestroy()}
}
