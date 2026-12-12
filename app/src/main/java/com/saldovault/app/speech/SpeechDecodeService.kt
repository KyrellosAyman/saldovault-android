package com.saldovault.app.speech

import android.app.Service
import android.content.Intent
import android.os.*
import android.os.Process
import android.util.Log
import com.saldovault.core.VoiceDecodePolicy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/** Private secondary process. Only this process enters native ASR for diary capture.
 * The wallet and microphone remain alive if a decoder dies. No files or credentials
 * are sent over IPC; one bounded PCM window is decoded and then discarded.
 */
class SpeechDecodeService : Service() {
    companion object {
        internal const val DECODE = 1
        internal const val CANCEL = 2
        internal const val RESULT = 3
        internal const val PCM = "pcm"
        internal const val LANGUAGE = "language"
        internal const val SESSION = "session"
        internal const val COMPACT = "compact"
        internal const val TEXT = "text"
    }

    private val busy = AtomicBoolean(false)
    private val stopping = AtomicBoolean(false)
    private lateinit var workerThread: HandlerThread
    private lateinit var worker: Handler
    private lateinit var endpoint: Messenger
    @Volatile private var engine: DiaryRecognizer? = null
    private var engineCompact: Boolean? = null
    private var engineLanguage: VoiceLanguage? = null
    @Volatile private var engineSession: String? = null
    @Volatile private var activeSession: String? = null
    @Volatile private var cancelledSession: String? = null

    // Only this dedicated subprocess can be retired. A non-responsive native
    // engine must not hold the wallet or next recording hostage indefinitely.
    private fun cancelSession(session: String) {
        cancelledSession = session
        runCatching { engine?.cancel() }
        Handler(Looper.getMainLooper()).postDelayed({
            if (activeSession == session && busy.get()) {
                Log.w("SaldoVoice", "Retiring stalled speech-only process")
                check(android.app.Application.getProcessName() == packageName + ":speechdecode")
                Process.killProcess(Process.myPid())
            }
        }, VoiceDecodePolicy.cancelGraceMillis)
    }

    override fun onCreate() {
        super.onCreate()
        workerThread = HandlerThread("private-voice-decode", Process.THREAD_PRIORITY_DEFAULT).apply { start() }
        worker = Handler(workerThread.looper)
        endpoint = Messenger(Handler(Looper.getMainLooper(), Handler.Callback { message ->
            if (message.sendingUid != Process.myUid()) return@Callback true
            when (message.what) {
                CANCEL -> {
                    val session = message.data.getString(SESSION)
                    if (session != null && (session == engineSession || session == activeSession)) {
                        cancelSession(session)
                    }
                }
                DECODE -> {
                    val reply = message.replyTo ?: return@Callback true
                    val id = message.arg1
                    val raw = message.data.getByteArray(PCM)
                    val compact = message.data.getBoolean(COMPACT, true)
                    val session = message.data.getString(SESSION)
                    val language = VoiceLanguage.fromId(message.data.getString(LANGUAGE))
                    if (session == null || session.length != 36 || raw == null || !VoiceDecodePolicy.validPcmByteCount(raw.size) ||
                        stopping.get() || !busy.compareAndSet(false, true)) {
                        raw?.fill(0)
                        respond(reply, id, null)
                    } else {
                        activeSession = session
                        if (!worker.post { decode(reply, id, session, raw, compact, language) }) {
                            activeSession = null
                            busy.set(false)
                            raw.fill(0)
                            respond(reply, id, null)
                        }
                    }
                }
            }
            true
        }))
    }

    override fun onBind(intent: Intent?): IBinder = endpoint.binder

    private fun decode(reply: Messenger, id: Int, session: String, raw: ByteArray, compact: Boolean, language: VoiceLanguage) {
        var pcm: FloatArray? = null
        var result: ByteArray? = null
        try {
            if (stopping.get() || cancelledSession == session) return
            val buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val audio = FloatArray(raw.size / 2) { buffer.short / 32768f }
            pcm = audio
            // Avoid loading any native model for constant (silent) PCM.
            if (audio.all { it == audio[0] }) {
                result = byteArrayOf()
                return
            }
            if (engine == null || engineCompact != compact || engineSession != session || engineLanguage != language) {
                engine?.close()
                engine = null
                engine = DiaryRecognizer(applicationContext, compactOnly = compact, englishOnly = language == VoiceLanguage.ENGLISH)
                engineLanguage = language
                engineCompact = compact
                engineSession = session
            }
            val recognizer = requireNotNull(engine)
            if (stopping.get() || cancelledSession == session) {
                recognizer.cancel()
                return
            }
            val threads = minOf(
                if (compact) VoiceDecodePolicy.previewThreads else VoiceDecodePolicy.reviewThreads,
                Runtime.getRuntime().availableProcessors()
            ).coerceAtLeast(1)
            result = recognizer.transcribe(audio, threads, language)
        } catch (e: Exception) {
            // No audio, transcript, paths, credentials or balances in diagnostics.
            Log.w("SaldoVoice", "Decoder request failed: ${e.javaClass.simpleName}")
        } catch (e: LinkageError) {
            Log.w("SaldoVoice", "Decoder runtime failed: ${e.javaClass.simpleName}")
        } finally {
            raw.fill(0)
            pcm?.fill(0f)
            activeSession = null
            busy.set(false)
            respond(reply, id, if (stopping.get() || cancelledSession == session) null else result)
            result?.fill(0)
        }
    }

    private fun respond(reply: Messenger, id: Int, result: ByteArray?) {
        // Bound replies as well; a corrupted native response must not overflow Binder.
        val safe = result?.takeIf { it.size <= 64 * 1024 }
        runCatching {
            reply.send(Message.obtain(null, RESULT, id, 0).apply {
                data = Bundle().apply { putByteArray(TEXT, safe) }
            })
        }
    }

    override fun onDestroy() {
        stopping.set(true)
        // Cancellation is thread-safe; native close is performed by the owning thread.
        activeSession?.let(::cancelSession) ?: runCatching { engine?.cancel() }
        worker.post {
            runCatching { engine?.close() }
            engine = null
        }
        workerThread.quitSafely()
        super.onDestroy()
    }
}

