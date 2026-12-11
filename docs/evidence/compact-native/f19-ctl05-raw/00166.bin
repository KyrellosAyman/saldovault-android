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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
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
    @Volatile private var activeRecognizer:DiaryRecognizer?=null
    private var latestStartId=0
    private var arabic=false
    override fun onCreate() {
        super.onCreate()
        scope.launch {
            (application as VaultApp).repository.dao.observeDocuments()
                .map { rows->rows.firstOrNull { it.id=="setting:language" }?.payload=="ar" }
                .distinctUntilChanged().collect { current->withContext(Dispatchers.Main) {
                    if(arabic!=current) {
                        arabic=current
                        if(session!=null)runCatching { showForeground(captureFinished) }
                            .onFailure { pauseProcessing("Speech could not start. Open the app to resume saved audio.") }
                    }
                } }
        }
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        latestStartId=startId
        if(intent?.action=="stop") {
            arabic=intent.getBooleanExtra("arabic",arabic)
            val wasRecording=recording;recording=false;runCatching { audio?.stop() }
            if(!wasRecording)pauseProcessing("Processing paused. Saved audio can be resumed.")
            return START_NOT_STICKY
        }
        if(session!=null)return START_NOT_STICKY
        if(intent?.action !in listOf("start","resume")){stopSelf();return START_NOT_STICKY}
        val resume=intent?.action=="resume"
        arabic=intent?.getBooleanExtra("arabic",false)==true
        if(!resume&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY}
        val id=if(resume)intent?.getStringExtra("session")?:run { stopSelf();return START_NOT_STICKY }else UUID.randomUUID().toString()
        if(!Regex("[a-f0-9-]{36}").matches(id)){stopSelf();return START_NOT_STICKY}
        session=id;recording=!resume;captureFinished=resume
        try { showForeground(resume) }catch(e:Exception){pauseProcessing("Speech could not start. Open the app to resume saved audio.");return START_NOT_STICKY}
        wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SaldoVault:diary")
        keepAwake()
        scope.launch {
            try { (application as VaultApp).repository.setting("speechAttention","");if(resume)process(id)else record(id) }
            finally { wake?.takeIf { it.isHeld }?.release();wake=null;withContext(Dispatchers.Main){session=null;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(latestStartId)} }
        }
        return START_NOT_STICKY
    }
    private fun showForeground(processing:Boolean) {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("voice",trDeviceMessage(arabic,"Voice diary","اليومية الصوتية"),NotificationManager.IMPORTANCE_LOW))
        val pending=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,2,Intent(this,DiaryService::class.java).setAction("stop"),PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(this,"voice").setSmallIcon(R.drawable.ic_vault).setContentTitle(trDeviceMessage(arabic,"Voice diary","اليومية الصوتية")).setContentText(if(processing)trDeviceMessage(arabic,"Processing saved audio","جارٍ تفريغ الصوت المحفوظ")else trDeviceMessage(arabic,"Recording on this phone","جارٍ التسجيل على هذا الهاتف")).setContentIntent(pending).addAction(0,if(processing)trDeviceMessage(arabic,"Pause","إيقاف مؤقت")else trDeviceMessage(arabic,"Stop","إيقاف"),stop).setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        if(android.os.Build.VERSION.SDK_INT>=29)startForeground(500,notification,SpeechForeground.type(processing))else startForeground(500,notification)
    }
    private fun pauseProcessing(reason:String) {
        recording=false;captureFinished=true;runCatching { audio?.stop() };activeRecognizer?.cancel()
        val id=session
        (application as VaultApp).scope.launch {
            val repo=(application as VaultApp).repository
            repo.setting("speechAttention",reason)
            if(id!=null)repo.db.withTransaction { repo.dao.document(id)?.let { row->repo.dao.document(row.copy(payload=JSONObject(row.payload).put("status","interrupted").put("processingError",reason).toString())) } }
        }
        scope.cancel();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
    }
    override fun onTimeout(startId:Int,fgsType:Int){pauseProcessing("Android paused background processing. Saved audio can be resumed from the app.")}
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
            finally {
                frame.fill(0);floats.fill(0f);if(vad!=0L)WhisperNative.vadClose(vad)
                try {
                    if(currentCoroutineContext().isActive)repo.db.withTransaction {
                        repo.dao.document(id)?.let { row->
                            val payload=JSONObject(row.payload)
                            if(payload.optString("status")=="recording")repo.dao.document(row.copy(payload=payload.put("status","processing").toString()))
                        }
                    }
                }finally { captureFinished=true }
            }
            if(currentCoroutineContext().isActive)withContext(Dispatchers.Main){runCatching { showForeground(true) }.onFailure { pauseProcessing("Android paused processing. Saved audio can be resumed from the app.") }}
            processing.join()
        }
    }
    private suspend fun process(id:String) {
        val repo=(application as VaultApp).repository;val secrets=DeviceSecrets(this)
        var recognizer:DiaryRecognizer?=null
        try {
            repo.db.withTransaction {
                val row=requireNotNull(repo.dao.document(id))
                val payload=JSONObject(row.payload).put("status",if(recording)"recording"else"processing")
                payload.remove("processingError")
                repo.dao.document(row.copy(payload=payload.toString()))
            }
            recognizer=DiaryRecognizer(this);activeRecognizer=recognizer;currentCoroutineContext().ensureActive()
            var transcript=JSONObject(repo.dao.document(id)?.payload?:"{}").optString("transcript")
            while(true) {
                currentCoroutineContext().ensureActive();keepAwake()
                val queued=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").filter { JSONObject(it.payload).optString("status")!="done" }.minByOrNull { JSONObject(it.payload).getInt("sequence") }
                if(queued==null){if(captureFinished)break;delay(250);continue}
                val j=JSONObject(queued.payload)
                val file=File(j.getString("path")).canonicalFile
                require(file.path.startsWith(File(noBackupFilesDir,"voice/$id").canonicalPath+File.separator)){"Invalid saved audio path"}
                val bytes=secrets.unseal(AtomicFile(file).readFully())
                val buffer=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val pcm=FloatArray(bytes.size/2){buffer.short/32768f}
                val result=try { requireNotNull(recognizer.transcribe(pcm,minOf(4,Runtime.getRuntime().availableProcessors()))){"Local transcription failed"} }finally { bytes.fill(0);pcm.fill(0f) }
                val text=try { currentCoroutineContext().ensureActive();String(result,Charsets.UTF_8).trim() }finally{result.fill(0)}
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
        catch(e:Exception){recording=false;runCatching { audio?.stop() };val j=JSONObject(repo.dao.document(id)?.payload?:"{}");val ar=repo.metadata(listOf("setting")).setting("language","en")=="ar";j.put("status","interrupted").put("processingError",trDeviceMessage(ar,"Speech processing stopped. Saved audio is retained; try Resume saved audio.","توقفت معالجة الصوت. الصوت المحفوظ متاح؛ حاول استكماله."));repo.dao.document(DocumentRow(id,"voice",j.toString()))}
        finally { activeRecognizer=null;recognizer?.close() }
    }
    override fun onDestroy(){recording=false;activeRecognizer?.cancel();runCatching { audio?.stop() };wake?.takeIf { it.isHeld }?.release();scope.cancel();super.onDestroy()}
}
