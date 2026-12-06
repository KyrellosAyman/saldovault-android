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
import com.saldovault.core.VoiceNoteLimit
import com.saldovault.core.VoiceDecodePolicy
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.UUID

internal data class LiveVoiceNote(
    val samples: Int = 0, val level: Float = 0f, val starting: Boolean = true,
    val transcript: String = "", val previewAvailable: Boolean = true, val stopping: Boolean = false
)

/** Foreground capture with encrypted windows and explicitly requested transcription. */
class DiaryService:Service() {
    companion object {
        private val _liveNote = MutableStateFlow<LiveVoiceNote?>(null)
        internal val liveNote = _liveNote.asStateFlow()
    }
    private val recorderLock = Any()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var recording=false
    @Volatile private var captureFinished=false
    private var audio:AudioRecord?=null
    private var session:String?=null
    private var wake:PowerManager.WakeLock?=null
    @Volatile private var activeDecoder:SpeechDecodeClient?=null
    @Volatile private var processingActive=false
    private var latestStartId=0
    private var arabic=false
    override fun onCreate() {
        super.onCreate()
        scope.launch {
            try {
                (application as VaultApp).repository.dao.observeDocuments()
                .map { rows->rows.firstOrNull { it.id=="setting:language" }?.payload=="ar" }
                .distinctUntilChanged().collect { current->withContext(Dispatchers.Main) {
                    if(arabic!=current) {
                        arabic=current
                        if(session!=null)runCatching { showForeground(captureFinished) }
                            .onFailure { pauseProcessing("Speech could not start. Open the app to resume saved audio.") }
                    }
                } }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Recording does not depend on the settings observer. */ }
        }
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        latestStartId=startId
        if(intent?.action=="stop") {
            arabic=intent.getBooleanExtra("arabic",arabic)
            if(session==null) stopSelf(startId)
            else if(recording) stopCapture()
            else if(captureFinished && _liveNote.value == null && processingActive) {
                pauseProcessing("Processing paused. Saved audio can be resumed.")
            }
            return START_NOT_STICKY
        }
        if(session!=null)return START_NOT_STICKY
        if(intent?.action !in listOf("start","resume")){stopSelf();return START_NOT_STICKY}
        val resume=intent?.action=="resume"
        arabic=intent?.getBooleanExtra("arabic",false)==true
        val requestedLanguage = VoiceLanguage.fromId(intent?.getStringExtra(VoiceLanguage.extra))
        if(!resume&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stopSelf();return START_NOT_STICKY}
        val id=if(resume)intent?.getStringExtra("session")?:run { stopSelf();return START_NOT_STICKY }else UUID.randomUUID().toString()
        if(!Regex("[a-f0-9-]{36}").matches(id)){stopSelf();return START_NOT_STICKY}
        session=id;recording=!resume;captureFinished=resume;processingActive=resume
        if(!resume) _liveNote.value = LiveVoiceNote()
        try { showForeground(resume) }catch(e:Exception){pauseProcessing("Speech could not start. Open the app to resume saved audio.");return START_NOT_STICKY}
        wake=runCatching { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SaldoVault:diary") }.getOrNull()
        keepAwake()
        scope.launch {
            try {
                (application as VaultApp).repository.setting("speechAttention","")
                if(resume)process(id, requestedLanguage)else record(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Setup, storage and repository errors must not escape a top-level launch.
                runCatching { markInterrupted(id, "Audio capture failed") }
            } finally {
                activeDecoder?.close();activeDecoder=null
                _liveNote.value=null;processingActive=false
                runCatching { wake?.takeIf { it.isHeld }?.release() };wake=null
                withContext(NonCancellable+Dispatchers.Main) {
                    session=null;runCatching { stopForeground(STOP_FOREGROUND_REMOVE) };stopSelf(latestStartId)
                }
            }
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
    private suspend fun markInterrupted(id:String?,reason:String) {
        val repo=(application as VaultApp).repository
        repo.setting("speechAttention",reason)
        if(id!=null) repo.db.withTransaction {
            repo.dao.document(id)?.let { row ->
                val payload = JSONObject(row.payload)
                if(payload.optString("status") in setOf("recording","processing")) {
                    if(payload.optString("status") == "recording") {
                        val samples = repo.dao.documentsByPrefix("voicechunk","chunk:$id:%")
                            .sumOf { JSONObject(it.payload).optInt("newSamples",0).toLong() }
                        payload.put("reviewAudio",true).put("durationSamples",samples.coerceIn(0L,VoiceNoteLimit.maxSamples.toLong()))
                    }
                    repo.dao.document(row.copy(payload=payload.put("status","interrupted").put("processingError",reason).toString()))
                }
            }
        }
    }
    private fun pauseProcessing(reason:String) {
        stopCapture();captureFinished=true;activeDecoder?.close()
        val id=session
        (application as VaultApp).scope.launch {
            try { markInterrupted(id,reason) }
            catch (e:CancellationException) { throw e }
            catch (_:Exception) { /* Startup recovery will retain already committed chunks. */ }
        }
        scope.cancel();runCatching { stopForeground(STOP_FOREGROUND_REMOVE) };stopSelf()
    }
    override fun onTimeout(startId:Int,fgsType:Int){pauseProcessing("Android paused background processing. Saved audio can be resumed from the app.")}
    private fun keepAwake(){runCatching { wake?.let { if(!it.isHeld)it.acquire(10*60*1000L) } }}
    private fun stopCapture() = synchronized(recorderLock) {
        recording = false
        _liveNote.update { it?.copy(stopping = true) }
        runCatching { audio?.stop() }
    }

    private fun startMicrophone(): AudioRecord? = synchronized(recorderLock) {
        if (!recording) return@synchronized null
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Microphone permission was revoked")
        }
        val rate = VoiceNoteLimit.sampleRate
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(min > 0) { "Microphone capture unavailable" }
        for (source in listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            val candidate = try {
                AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 64000))
            } catch (_: IllegalArgumentException) {
                continue
            }
            try {
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    candidate.startRecording()
                    if (candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audio = candidate
                        return@synchronized candidate
                    }
                }
            } catch (_: IllegalStateException) {
                // An unavailable route can still leave the standard microphone usable.
            } finally {
                if (audio !== candidate) candidate.release()
            }
        }
        error("Microphone capture unavailable")
    }

    private suspend fun record(id: String) {
        val repo = (application as VaultApp).repository
        val dir = File(noBackupFilesDir, "voice/$id").apply { check(mkdirs() || isDirectory) }
        val secrets = DeviceSecrets(this)
        val windows = SpeechWindows()
        val frame = ShortArray(512)
        val payload = JSONObject().put("status", "recording").put("startedAt", System.currentTimeMillis()).put("transcript", "")
        var sequence = 0
        var storedSamples = 0
        var captured = 0
        var pending = 0
        var captureError: String? = null
        var audioWriteFailed = false
        var deadline: Job? = null
        // Queue only encrypted chunk IDs. Capture never waits on inference, and a
        // single worker owns the model and processes windows in recording order.
        val previews = Channel<String>(32)
        var previewJob: Job? = null
        repo.dao.document(DocumentRow(id, "voice", payload.toString()))

        suspend fun save(slice: AudioSlice) {
            val bytes = ByteBuffer.allocate(slice.samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            slice.samples.forEach(bytes::putShort)
            val file = AtomicFile(File(dir, "${sequence.toString().padStart(8, '0')}.pcm.aes"))
            val raw = bytes.array()
            try {
                check(slice.startSample+slice.overlapSamples==storedSamples.toLong()) { "Audio windows are not contiguous" }
                val out = file.startWrite()
                try { out.write(secrets.seal(raw)); file.finishWrite(out) }
                catch (e: Exception) { file.failWrite(out); throw e }
                val metadata = JSONObject().put("session", id).put("sequence", sequence)
                    .put("path", file.baseFile.absolutePath).put("status", "queued")
                    .put("startSample", slice.startSample).put("newSamples", slice.newSamples).put("overlapSamples", slice.overlapSamples)
                try { repo.dao.document(DocumentRow("chunk:$id:$sequence", "voicechunk", metadata.toString())) }
                catch (e: Exception) { file.delete(); throw e }
                previews.trySend("chunk:$id:$sequence")
                sequence++
                storedSamples += slice.newSamples
            } finally {
                raw.fill(0)
                slice.samples.fill(0)
            }
        }

        try {
            DiaryAudio.stopPlayback()
            val recorder = startMicrophone() ?: return
            _liveNote.value = LiveVoiceNote(starting = false)
            previewJob = scope.launch {
                val decoder = SpeechDecodeClient(this@DiaryService)
                activeDecoder = decoder
                try {
                    var transcript = ""
                    for (chunkId in previews) {
                        ensureActive()
                        val row = repo.dao.document(chunkId) ?: continue
                        val chunk = JSONObject(row.payload)
                        val file = File(chunk.getString("path")).canonicalFile
                        require(file.path.startsWith(dir.canonicalPath + File.separator))
                        val bytes = secrets.unseal(AtomicFile(file).readFully())
                        val result = try {
                            // The preview is deliberately lightweight and lives outside the recorder.
                            decoder.decode(bytes, VoiceLanguage.AUTOMATIC, compact = true, preview = true)
                        } finally {
                            bytes.fill(0)
                        }
                        val text = try {
                            ensureActive()
                            requireNotNull(result) { "Live transcription unavailable" }
                            String(result, Charsets.UTF_8).trim().let { if (it == "[BLANK_AUDIO]") "" else it }
                        } finally { result?.fill(0) }
                        // Keep preview provisional; final review always decodes the original
                        // encrypted audio with the best available safe model.
                        transcript = TranscriptJoiner.append(transcript, text)
                        _liveNote.update { it?.copy(transcript = transcript) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _liveNote.update { it?.copy(previewAvailable = false) }
                } finally {
                    decoder.close()
                    if (activeDecoder === decoder) activeDecoder = null
                }
            }
            deadline = scope.launch { delay(VoiceNoteLimit.deadlineMillis); stopCapture() }
            while (recording && captured < VoiceNoteLimit.maxSamples) {
                val count = VoiceNoteLimit.readableSamples(captured, frame.size - pending)
                val read = recorder.read(frame, pending, count)
                if (read < 0) {
                    if (!recording) break
                    error("Microphone capture interrupted")
                }
                if (read == 0) { delay(10); continue }
                captured += read
                pending += read
                if (pending == frame.size) {
                    val level = VoiceNoteLimit.rms(frame, pending)
                    if (VoiceDecodePolicy.reportSamples(captured)) {
                        _liveNote.update { it?.copy(samples = captured, level = level, starting = false) }
                    }
                    val slice = windows.accept(frame, speech = level >= 0.006f)
                    pending = 0
                    if (slice != null) try {
                        save(slice)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        audioWriteFailed = true
                        captureError = "Final audio could not be saved"
                        break
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            captureError = "Microphone capture interrupted"
        } finally {
            deadline?.cancel()
            stopCapture()
            synchronized(recorderLock) { audio?.release(); audio = null }
            try {
                val tail=frame.copyOf(pending)
                try {
                    windows.finish(tail)?.let { slice ->
                        if (!audioWriteFailed&&currentCoroutineContext().isActive) save(slice) else slice.samples.fill(0)
                    }
                } finally { tail.fill(0) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                captureError = "Final audio could not be saved"
            } finally {
                // Stop preview inference before exposing resumable saved audio.
                // All encrypted audio windows remain queued for final transcription.
                previews.close()
                activeDecoder?.close()
                withContext(NonCancellable) { previewJob?.cancelAndJoin() }
                frame.fill(0)
                captureFinished=true
                if (currentCoroutineContext().isActive) {
                    if (storedSamples == 0) {
                        repo.dao.deleteDocument(id)
                        dir.delete()
                        captureError?.let { repo.setting("speechAttention", it) }
                    } else {
                        payload.put("status", "interrupted").put("reviewAudio", true).put("durationSamples", storedSamples)
                        captureError?.let { payload.put("error", it) }
                        repo.dao.document(DocumentRow(id, "voice", payload.toString()))
                    }
                }
                _liveNote.value = null
            }
        }
    }
    private suspend fun process(id: String, requestedLanguage: VoiceLanguage) {
        val repo=(application as VaultApp).repository;val secrets=DeviceSecrets(this)
        var decoder:SpeechDecodeClient?=null
        try {
            val language = repo.db.withTransaction {
                val row = repo.dao.document(id) ?: return@withTransaction null
                val payload = JSONObject(row.payload)
                if (payload.optString("status") != "interrupted") return@withTransaction null
                val selected = if (payload.optBoolean("reviewAudio")) requestedLanguage
                    else VoiceLanguage.fromId(payload.optString(VoiceLanguage.extra))
                payload.put(VoiceLanguage.extra, selected.id)
                payload.put("status", "processing")
                payload.remove("processingError")
                payload.remove("reviewAudio")
                repo.dao.document(row.copy(payload=payload.toString()))
                selected
            } ?: return
            val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            // Respect current memory pressure before loading the optional heavy model.
            var compact = memory.lowMemory || (SawtPack.installed(this) != null &&
                !VoiceDecodePolicy.canAttemptFull(memory.totalMem,memory.availMem,memory.lowMemory))
            fun newDecoder(): SpeechDecodeClient = SpeechDecodeClient(this).also {
                decoder=it;activeDecoder=it
            }
            newDecoder()
            currentCoroutineContext().ensureActive()
            var transcript=JSONObject(repo.dao.document(id)?.payload?:"{}").optString("transcript")
            while(true) {
                currentCoroutineContext().ensureActive();keepAwake()
                val queued=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").filter { JSONObject(it.payload).optString("status")!="done" }.minByOrNull { JSONObject(it.payload).getInt("sequence") }
                if(queued==null){if(captureFinished)break;delay(250);continue}
                val j=JSONObject(queued.payload)
                val file=File(j.getString("path")).canonicalFile
                require(file.path.startsWith(File(noBackupFilesDir,"voice/$id").canonicalPath+File.separator)){"Invalid saved audio path"}
                val bytes=secrets.unseal(AtomicFile(file).readFully())
                val result=try {
                    var decoded = requireNotNull(decoder).decode(bytes,language,compact,preview=false)
                    currentCoroutineContext().ensureActive()
                    if(decoded==null && !compact) {
                        // Decoder process death, timeout or native error: try a fresh compact
                        // worker once, never repeatedly relaunch the failing heavy model.
                        decoder?.close()
                        compact=true
                        delay(200)
                        decoded=newDecoder().decode(bytes,language,compact=true,preview=false)
                    }
                    requireNotNull(decoded){"Local transcription failed"}
                } finally { bytes.fill(0) }
                val text=try {
                    currentCoroutineContext().ensureActive()
                    String(result,Charsets.UTF_8).trim().let { if (it == "[BLANK_AUDIO]") "" else it }
                }finally{result.fill(0)}
                j.remove("automaticPreview")
                transcript=TranscriptJoiner.append(transcript,text)
                // A crash can commit the chunk, transcript and extracted draft only together.
                repo.db.withTransaction {
                    val voice=JSONObject(requireNotNull(repo.dao.document(id)).payload).put("status",if(recording)"recording"else"processing").put("transcript",transcript)
                    if(compact)voice.put("speechQuality","compact")
                    repo.dao.document(queued.copy(payload=j.put("status","done").put("transcript",text).toString()))
                    repo.dao.document(DocumentRow(id,"voice",voice.toString()))
                    if (transcript.isNotBlank()) CaptureService(repo).ingest(transcript,"voice:$id",replaceDraft=true,provisional=true,occurredAt=Instant.ofEpochMilli(voice.optLong("startedAt",System.currentTimeMillis())))
                }
            }
            repo.db.withTransaction {
                val j=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                j.put("status",if(j.has("error"))"partial"else"ready")
                if (transcript.isNotBlank()) CaptureService(repo).ingest(transcript,"voice:$id",replaceDraft=true,provisional=false,occurredAt=Instant.ofEpochMilli(j.optLong("startedAt",System.currentTimeMillis())))
                repo.dao.document(DocumentRow(id,"voice",j.toString()))
            }
        }catch(e:CancellationException){throw e}
        catch(e:Exception){recording=false;runCatching { audio?.stop() };val j=JSONObject(repo.dao.document(id)?.payload?:"{}");val ar=repo.metadata(listOf("setting")).setting("language","en")=="ar";j.put("status","interrupted").put("processingError",trDeviceMessage(ar,"Speech processing stopped. Saved audio is retained; try Resume saved audio.","توقفت معالجة الصوت. الصوت المحفوظ متاح؛ حاول استكماله."));repo.dao.document(DocumentRow(id,"voice",j.toString()))}
        finally { decoder?.close();if(activeDecoder===decoder)activeDecoder=null }
    }
    override fun onDestroy(){stopCapture();_liveNote.value=null;activeDecoder?.close();runCatching { wake?.takeIf { it.isHeld }?.release() };scope.cancel();super.onDestroy()}
}
