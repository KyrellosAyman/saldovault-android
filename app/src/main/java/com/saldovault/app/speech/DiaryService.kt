package com.saldovault.app.speech

import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.os.IBinder
import android.os.PowerManager
import android.util.AtomicFile
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import com.saldovault.app.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.app.integration.clearCompletedTranscripts
import com.saldovault.core.TranscriptJoiner
import com.saldovault.core.VoiceText
import com.saldovault.core.SpeechWindows
import com.saldovault.core.AudioSlice
import com.saldovault.core.VoiceNoteLimit
import com.saldovault.core.VoiceDecodePolicy
import com.saldovault.core.VoiceTranscriptionProgress
import kotlinx.coroutines.*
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
    val transcript: String = "", val previewAvailable: Boolean = true, val stopping: Boolean = false,
    val processedSamples: Int = 0, val phase: String = "waiting"
)

/** Capture and final transcription share one durable foreground session. */
class DiaryService:Service() {
    companion object {
        private val _liveNote = MutableStateFlow<LiveVoiceNote?>(null)
        internal val liveNote = _liveNote.asStateFlow()
        @Volatile internal var activeSessionId: String? = null
            private set
    }
    private val recorderLock = Any()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var recording=false
    @Volatile private var captureFinished=false
    private var audio:AudioRecord?=null
    @Volatile private var session:String?=null
    private var wake:PowerManager.WakeLock?=null
    @Volatile private var activeDecoder:SpeechDecodeClient?=null
    @Volatile private var processingActive=false
    private var latestStartId=0
    @Volatile private var arabic=false
    @Volatile private var processingPercent=0
    @Volatile private var processingPhase="waiting"
    @Volatile private var finalTotalSamples=0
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
            return START_NOT_STICKY
        }
        if (intent?.action == "pause") {
            if (captureFinished && processingActive) pauseProcessing("Processing paused. Saved audio can be resumed.")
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
        session=id;activeSessionId=id;recording=!resume;captureFinished=resume;processingActive=resume
        processingPercent=0;processingPhase="waiting";finalTotalSamples=0
        if(!resume) _liveNote.value = LiveVoiceNote()
        try { showForeground(resume) }catch(e:Exception){pauseProcessing("Speech could not start. Open the app to resume saved audio.");return START_NOT_STICKY}
        wake=runCatching { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SaldoVault:diary") }.getOrNull()
        keepAwake()
        scope.launch {
            try {
                (application as VaultApp).repository.setting("speechAttention","")
                if(resume) {
                    if(!process(id, requestedLanguage)) markInterrupted(id, "Speech processing stopped. Saved audio is retained; try Resume saved audio.")
                } else record(id, requestedLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Never log any user note text or encrypted file paths.
                Log.w("SaldoVoice", "Voice session failed: ${e.javaClass.simpleName}")
                runCatching { markInterrupted(id, "Audio capture failed") }
            } finally {
                activeDecoder?.close();activeDecoder=null
                _liveNote.value=null;processingActive=false
                runCatching { wake?.takeIf { it.isHeld }?.release() };wake=null
                withContext(NonCancellable+Dispatchers.Main) {
                    session=null;activeSessionId=null;runCatching { stopForeground(STOP_FOREGROUND_REMOVE) };stopSelf(latestStartId)
                }
            }
        }
        return START_NOT_STICKY
    }
    private fun notification(processing:Boolean): Notification {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("voice",trDeviceMessage(arabic,"Voice diary","اليومية الصوتية"),NotificationManager.IMPORTANCE_LOW))
        val pending=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        // Distinct actions prevent a delayed second Stop tap from pausing transcription.
        val action=if(processing)"pause"else"stop"
        val stop=PendingIntent.getService(this,if(processing)3 else 2,Intent(this,DiaryService::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE)
        val text=if(processing) {
            val stage=when(processingPhase) {
                "waiting" -> trDeviceMessage(arabic,"Preparing local speech engine","جارٍ تجهيز نموذج الصوت المحلي")
                "retrying" -> trDeviceMessage(arabic,"Retrying local speech engine","جارٍ إعادة محاولة التفريغ")
                "finalizing" -> trDeviceMessage(arabic,"Saving transcript and suggestions","جارٍ حفظ النص والاقتراحات")
                else -> trDeviceMessage(arabic,"Transcribing","جارٍ التفريغ")
            }
            "$stage · $processingPercent%"
        }
            else trDeviceMessage(arabic,"Recording and transcribing on this phone","جارٍ التسجيل والتفريغ على هذا الهاتف")
        return NotificationCompat.Builder(this,"voice").setSmallIcon(R.drawable.ic_vault)
            .setContentTitle(trDeviceMessage(arabic,"Voice diary","اليومية الصوتية"))
            .setContentText(text).setContentIntent(pending)
            .addAction(0,if(processing)trDeviceMessage(arabic,"Pause","إيقاف مؤقت")else trDeviceMessage(arabic,"Stop","إيقاف"),stop)
            .setOngoing(true).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .apply { if(processing)setProgress(100,processingPercent,false) }.build()
    }
    private fun showForeground(processing:Boolean) {
        val notification=notification(processing)
        if(android.os.Build.VERSION.SDK_INT>=29)startForeground(500,notification,SpeechForeground.type(processing))else startForeground(500,notification)
    }
    private fun publishProgress(processed:Int,total:Int,complete:Boolean=false) {
        val next=VoiceTranscriptionProgress.percent(processed,if(finalTotalSamples>0)finalTotalSamples else total,complete)
        val changed=next!=processingPercent
        processingPercent=next
        if(changed&&captureFinished&&processingActive)runCatching {
            getSystemService(NotificationManager::class.java).notify(500,notification(true))
        }
    }
    private suspend fun phase(id: String, value: String) {
        if (processingPhase == value) return
        val repo = (application as VaultApp).repository
        repo.db.withTransaction {
            val row = requireNotNull(repo.dao.document(id))
            val note = JSONObject(row.payload)
            if (note.optString("status") in setOf("recording", "processing")) {
                repo.dao.document(row.copy(payload = note.put("processingPhase", value).toString()))
            }
        }
        processingPhase = value
        _liveNote.update { it?.copy(phase = value) }
        if (captureFinished && processingActive) runCatching {
            getSystemService(NotificationManager::class.java).notify(500, notification(true))
        }
    }
    private suspend fun markInterrupted(id:String?,reason:String) {
        val repo=(application as VaultApp).repository
        val changed=if(id!=null) repo.db.withTransaction {
            repo.dao.document(id)?.let { row ->
                val payload = JSONObject(row.payload)
                if(payload.optString("status") in setOf("recording","processing")) {
                    if(payload.optString("status") == "recording") {
                        val samples = repo.dao.documentsByPrefix("voicechunk","chunk:$id:%")
                            .sumOf { JSONObject(it.payload).optInt("newSamples",0).toLong() }
                        payload.put("reviewAudio",payload.optString("transcript").isBlank() && payload.optInt("processedSamples")==0)
                            .put("durationSamples",samples.coerceIn(0L,VoiceNoteLimit.maxSamples.toLong()))
                    }
                    payload.remove("processingPhase")
                    repo.dao.document(row.copy(payload=payload.put("status","interrupted").put("processingError",reason).toString()))
                    true
                } else false
            } ?: false
        } else false
        if(changed)repo.setting("speechAttention",reason)
    }
    private fun preserveAfterCancellation(id:String?,reason:String) {
        val job=scope.coroutineContext[Job]
        (application as VaultApp).scope.launch {
            try {
                // Never race an in-flight transaction; already committed chunks remain done.
                job?.join()
                markInterrupted(id,reason)
            } catch (e:CancellationException) { throw e }
              catch (_:Exception) { /* Startup recovery retains committed chunks. */ }
        }
    }
    private fun pauseProcessing(reason:String) {
        stopCapture();activeDecoder?.close()
        val id=session
        scope.cancel()
        preserveAfterCancellation(id,reason)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) };stopSelf()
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

    private suspend fun record(id: String, language: VoiceLanguage):Unit = coroutineScope {
        val repo = (application as VaultApp).repository
        val dir = File(noBackupFilesDir, "voice/$id").apply { check(mkdirs() || isDirectory) }
        val secrets = DeviceSecrets(this@DiaryService)
        val windows = SpeechWindows()
        val frame = ShortArray(512)
        val payload = JSONObject().put("status", "recording").put("startedAt", System.currentTimeMillis()).put("transcript", "")
            .put(VoiceLanguage.extra,language.id).put("processedSamples",0)
        var sequence = 0
        var storedSamples = 0
        var captured = 0
        var pending = 0
        var captureError: String? = null
        var audioWriteFailed = false
        var deadline: Job? = null
        // A single decoder consumes committed encrypted windows in order, while
        // the recorder keeps capturing. Its completed results are the final results.
        // The database itself is the queue, so no window can be dropped by backpressure.
        var decodeJob: Deferred<Boolean>? = null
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
                    .put("startsAfterPause",slice.startsAfterPause)
                try { repo.dao.document(DocumentRow("chunk:$id:$sequence", "voicechunk", metadata.toString())) }
                catch (e: Exception) { file.delete(); throw e }
                sequence++
                storedSamples += slice.newSamples
            } finally {
                raw.fill(0)
                slice.samples.fill(0)
            }
        }

        try {
            DiaryAudio.stopPlayback()
            val recorder = startMicrophone() ?: return@coroutineScope
            _liveNote.value = LiveVoiceNote(starting = false)
            decodeJob = async {
                process(id, language, duringCapture = true).also { success ->
                    if(!success) _liveNote.update { it?.copy(previewAvailable = false) }
                }
            }
            deadline = launch { delay(VoiceNoteLimit.deadlineMillis); stopCapture() }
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
                frame.fill(0)
                if (!currentCoroutineContext().isActive || storedSamples == 0) {
                    activeDecoder?.close()
                    withContext(NonCancellable) { decodeJob?.cancelAndJoin() }
                    if (currentCoroutineContext().isActive) {
                        repo.dao.deleteDocument(id)
                        dir.delete()
                        captureError?.let { repo.setting("speechAttention", it) }
                    }
                } else {
                    // Hand off to media processing BEFORE exposing the completed recording.
                    // Merge the latest persisted transcript instead of overwriting it.
                    val done = repo.db.withTransaction {
                        val row=requireNotNull(repo.dao.document(id))
                        val current=JSONObject(row.payload)
                        current.put("status","processing").put("durationSamples",storedSamples)
                        current.remove("reviewAudio")
                        captureError?.let { current.put("error",it) }
                        repo.dao.document(row.copy(payload=current.toString()))
                        current.optInt("processedSamples")
                    }
                    processingActive=true
                    finalTotalSamples=storedSamples
                    processingPercent=VoiceTranscriptionProgress.percent(done,storedSamples)
                    withContext(Dispatchers.Main) { showForeground(true) }
                    // Publish EOF only AFTER the last chunk and the stable total are durable.
                    captureFinished=true
                }
                _liveNote.value = null
            }
        }
        if (storedSamples > 0) {
            // Do not cancel or restart successful live work. If its process died,
            // make one fresh attempt, skipping every already committed chunk.
            if(decodeJob?.await()!=true) {
                // Give the cancelled isolated process time to release native state.
                delay(VoiceDecodePolicy.reconnectDelayMillis)
                if (!process(id,language, forceCompact=true)) {
                    markInterrupted(id,"Speech processing stopped. Saved audio is retained; try Resume saved audio.")
                }
            }
        }
    }
    private suspend fun process(id: String, requestedLanguage: VoiceLanguage, duringCapture:Boolean=false, forceCompact:Boolean=false):Boolean {
        val repo=(application as VaultApp).repository;val secrets=DeviceSecrets(this)
        var decoder:SpeechDecodeClient?=null
        try {
            val language = repo.db.withTransaction {
                val row = repo.dao.document(id) ?: return@withTransaction null
                val payload = JSONObject(row.payload)
                val status=payload.optString("status")
                if (duringCapture && status !in setOf("recording","processing") ||
                    !duringCapture && status !in setOf("interrupted","processing")) return@withTransaction null
                val selected = if (payload.optBoolean("reviewAudio")) requestedLanguage
                    else VoiceLanguage.fromId(payload.optString(VoiceLanguage.extra))
                payload.put(VoiceLanguage.extra, selected.id)
                if(!duringCapture) {
                    val chunks=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").map { JSONObject(it.payload) }
                    payload.put("status","processing")
                        .put("durationSamples",chunks.sumOf { it.optInt("newSamples") })
                        .put("processedSamples",chunks.filter { it.optString("status")=="done" }.sumOf { it.optInt("newSamples") })
                }
                payload.remove("processingError")
                payload.put("processingPhase", "waiting")
                payload.remove("reviewAudio")
                repo.dao.document(row.copy(payload=payload.toString()))
                selected
            } ?: return false
            processingPhase="waiting"
            // Re-evaluate after each durable window. A single timeout should not
            // downgrade all remaining audio. Repeated failures keep the safe route.
            var failures=0
            fun newDecoder(): SpeechDecodeClient = SpeechDecodeClient(this).also {
                decoder=it;activeDecoder=it
            }
            newDecoder()
            currentCoroutineContext().ensureActive()
            var transcript=JSONObject(repo.dao.document(id)?.payload?:"{}").optString("transcript")
            var processed=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").sumOf {
                JSONObject(it.payload).let { j->if(j.optString("status")=="done")j.optInt("newSamples")else 0 }
            }
            while(true) {
                currentCoroutineContext().ensureActive();keepAwake()
                // Snapshot EOF *before* searching: observing EOF after an empty
                // query could incorrectly skip the final just-committed window.
                val finished=captureFinished
                val chunks=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%")
                val total=chunks.sumOf { JSONObject(it.payload).optInt("newSamples") }
                if(finished && finalTotalSamples==0)finalTotalSamples=total
                publishProgress(processed,total)
                val queued=chunks.filter { JSONObject(it.payload).optString("status")!="done" }.minByOrNull { JSONObject(it.payload).getInt("sequence") }
                if(queued==null){if(finished)break;delay(100);continue}
                val j=JSONObject(queued.payload)
                val file=File(j.getString("path")).canonicalFile
                require(file.path.startsWith(File(noBackupFilesDir,"voice/$id").canonicalPath+File.separator)){"Invalid saved audio path"}
                val raw=secrets.unseal(AtomicFile(file).readFully())
                val skip=j.optBoolean("startsAfterPause") && j.optInt("overlapSamples")==16000 &&
                    j.optInt("newSamples")>0 && raw.size==32000+j.optInt("newSamples")*2
                val bytes=if(skip)raw.copyOfRange(32000,raw.size).also { raw.fill(0) } else raw
                val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
                val capturing = duringCapture && !captureFinished
                val catchUp = duringCapture && VoiceDecodePolicy.compactForCapture(
                    capturing, Runtime.getRuntime().availableProcessors(), total - processed)
                var compact = catchUp || failures>=2 || (forceCompact && processed==0) ||
                    !VoiceDecodePolicy.canAttemptBilingual(memory.totalMem,memory.availMem,memory.lowMemory)
                val result=try {
                    phase(id, "decoding")
                    var decoded = if (VoiceDecodePolicy.quietTail(bytes,skip)) byteArrayOf()
                        else requireNotNull(decoder).decode(bytes,language,compact,preview=capturing && !compact)
                    currentCoroutineContext().ensureActive()
                    if(decoded==null && (!forceCompact || !compact)) {
                        // Retire stale native work before binding a fresh worker, even
                        // if the previous request already used the compact model.
                        phase(id, "retrying")
                        decoder?.close()
                        failures++
                        compact=true
                        delay(VoiceDecodePolicy.reconnectDelayMillis)
                        decoded=newDecoder().decode(bytes,language,compact=true,preview=false)
                        if (decoded != null) phase(id, "decoding")
                    }
                    requireNotNull(decoded){"Local transcription failed"}
                } finally { bytes.fill(0) }
                val text=try {
                    currentCoroutineContext().ensureActive()
                    VoiceText.clean(String(result,Charsets.UTF_8))
                }finally{result.fill(0)}
                j.remove("automaticPreview")
                transcript=VoiceText.clean(if(!skip && j.optInt("overlapSamples",16000)>0)
                    TranscriptJoiner.append(transcript,text) else "$transcript $text")
                val nextProcessed=(processed+j.optInt("newSamples")).coerceIn(0,VoiceNoteLimit.maxSamples)
                currentCoroutineContext().ensureActive()
                // Persist speech before parsing financial fields. A parser/storage
                // failure in draft generation must never roll back decoded audio.
                val startedAt = repo.db.withTransaction {
                    val voice=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                        .put("transcript",transcript).put("processedSamples",nextProcessed)
                    if(compact)voice.put("speechQuality","compact")
                    repo.dao.document(queued.copy(payload=j.put("status","done").put("transcript",text).toString()))
                    repo.dao.document(DocumentRow(id,"voice",voice.toString()))
                    voice.optLong("startedAt",System.currentTimeMillis())
                }
                processed=nextProcessed
                _liveNote.update { it?.copy(transcript=transcript,processedSamples=processed,previewAvailable=true) }
                publishProgress(processed,total)
                // Provisional suggestions are best-effort, never eligible for posting.
                if (transcript.isNotBlank()) updateDraft(repo,id,transcript,startedAt,provisional=true)
            }
            currentCoroutineContext().ensureActive()
            phase(id, "finalizing")
            val startedAt=JSONObject(requireNotNull(repo.dao.document(id)).payload).optLong("startedAt",System.currentTimeMillis())
            val draftReady=transcript.isBlank() || updateDraft(repo,id,transcript,startedAt,provisional=false)
            repo.db.withTransaction {
                val j=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                j.put("status",if(j.has("error"))"partial"else"ready")
                    .put("processedSamples",processed)
                j.remove("processingPhase")
                j.remove("processingError")
                if (!draftReady) j.put("processingError", "Transcript saved. Edit the transcript to retry financial suggestions.")
                repo.dao.document(DocumentRow(id,"voice",j.toString()))
            }
            if (draftReady && transcript.isNotBlank()) {
                try { repo.clearCompletedTranscripts() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { Log.w("SaldoVoice", "Transcript cleanup deferred") }
            }
            publishProgress(processed,processed,complete=true)
            return true
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            Log.w("SaldoVoice", "Voice processing interrupted: ${e.javaClass.simpleName}")
            // A failed decoder must never stop microphone capture or overwrite
            // durable progress. The caller retries/resumes only the queued windows.
            return false
        }
        finally { decoder?.close();if(activeDecoder===decoder)activeDecoder=null }
    }
    private suspend fun updateDraft(repo: VaultRepository, id: String, text: String, startedAt: Long, provisional: Boolean): Boolean = try {
        withTimeoutOrNull(15_000L) {
            CaptureService(repo).ingest(text, "voice:$id", replaceDraft=true, provisional=provisional, occurredAt=Instant.ofEpochMilli(startedAt))
            true
        } ?: false
    } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        Log.w("SaldoVoice", "Suggestion generation failed: ${e.javaClass.simpleName}")
        false
    }

    override fun onDestroy(){
        val id=session
        stopCapture();_liveNote.value=null;activeDecoder?.close()
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        scope.cancel()
        if(id!=null)preserveAfterCancellation(id,"Processing paused. Saved audio can be resumed.")
        if(activeSessionId==id)activeSessionId=null
        super.onDestroy()
    }
}

