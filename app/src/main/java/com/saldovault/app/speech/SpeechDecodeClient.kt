package com.saldovault.app.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.*
import android.os.Process
import android.util.Log
import com.saldovault.core.VoiceDecodePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** One client, one outstanding decode. Binding death and timeout are ordinary
 * recoverable failures, not exceptions in the microphone/wallet process.
 */
internal class SpeechDecodeClient(context: Context) : AutoCloseable {
    private val app = context.applicationContext
    private val session = UUID.randomUUID().toString()
    private val lock = Any()
    private val serial = Mutex()
    private val connected = CompletableDeferred<Messenger?>()
    private data class Pending(val id: Int, val reply: CompletableDeferred<ByteArray?>)
    private var pending: Pending? = null
    private var remote: Messenger? = null
    private var bound = false
    private var failed = false
    private var closed = false
    private var nextId = 0

    private val reply = Messenger(Handler(Looper.getMainLooper(), Handler.Callback { message ->
        if (message.what != SpeechDecodeService.RESULT || message.sendingUid != Process.myUid()) return@Callback true
        val bytes = message.data.getByteArray(SpeechDecodeService.TEXT)
        synchronized(lock) {
            val request = pending
            if (!closed && request?.id == message.arg1 && request.reply.complete(bytes)) {
                pending = null
            } else bytes?.fill(0)
        }
        true
    }))

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            synchronized(lock) {
                if (closed || failed) return
                remote = Messenger(binder)
                connected.complete(remote)
            }
        }
        override fun onServiceDisconnected(name: ComponentName) = fail()
        override fun onBindingDied(name: ComponentName) = fail()
        override fun onNullBinding(name: ComponentName) = fail()
    }

    private fun fail() = synchronized(lock) {
        failed = true
        remote = null
        connected.complete(null)
        pending?.reply?.complete(null)
        pending = null
    }

    private suspend fun connect(): Messenger? {
        synchronized(lock) {
            if (closed || failed) return null
            remote?.let { return it }
            if (!bound) {
                bound = runCatching {
                    app.bindService(
                        Intent(app, SpeechDecodeService::class.java), connection,
                        Context.BIND_AUTO_CREATE
                    )
                }.getOrDefault(false)
                if (!bound) {
                    fail()
                    return null
                }
            }
        }
        return withTimeoutOrNull(VoiceDecodePolicy.bindTimeoutMillis) { connected.await() }.also {
            if (it == null) {
                Log.w("SaldoVoice", "Decoder binding unavailable")
                close()
            }
        }
    }

    suspend fun decode(raw: ByteArray, language: VoiceLanguage, compact: Boolean, preview: Boolean): ByteArray? =
        serial.withLock {
            if (!VoiceDecodePolicy.validPcmByteCount(raw.size)) return@withLock null
            val service = connect() ?: return@withLock null
            val request = synchronized(lock) {
                if (closed || failed) return@withLock null
                Pending(++nextId, CompletableDeferred()).also { pending = it }
            }
            try {
                service.send(Message.obtain(null, SpeechDecodeService.DECODE, request.id, 0).apply {
                    replyTo = reply
                    data = Bundle().apply {
                        putByteArray(SpeechDecodeService.PCM, raw)
                        putString(SpeechDecodeService.SESSION, session)
                        putString(SpeechDecodeService.LANGUAGE, language.id)
                        putBoolean(SpeechDecodeService.COMPACT, compact)
                    }
                })
                val timeout = VoiceDecodePolicy.requestTimeoutMillis(compact, preview)
                withTimeoutOrNull(timeout) { request.reply.await() }.also {
                    if (it == null) {
                        Log.w("SaldoVoice", "Decoder unavailable or failed; retiring binding")
                        close()
                    }
                }
            } catch (_: RemoteException) {
                Log.w("SaldoVoice", "Decoder process disconnected")
                close()
                null
            } finally {
                synchronized(lock) { if (pending === request) pending = null }
            }
        }

    override fun close() {
        val service: Messenger?
        val unbind: Boolean
        synchronized(lock) {
            if (closed) return
            closed = true
            service = remote
            remote = null
            unbind = bound
            bound = false
            connected.complete(null)
            pending?.reply?.complete(null)
            pending = null
        }
        runCatching { service?.send(Message.obtain(null, SpeechDecodeService.CANCEL).apply {
            data = Bundle().apply { putString(SpeechDecodeService.SESSION, session) }
        }) }
        if (unbind) runCatching { app.unbindService(connection) }
    }
}

