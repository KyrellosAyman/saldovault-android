package com.saldovault.app

import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import ai.moonshine.voice.JNI
import ai.moonshine.voice.Transcriber
import ai.moonshine.voice.TranscriberOption
import com.saldovault.app.speech.BundledSpeech
import com.saldovault.app.speech.WhisperNative
import com.saldovault.core.LanguageRouter
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Shared LAB-ONLY helpers for DualEngineOracleTest and MultiEntryProductionPathTest. Nothing here is referenced by production code.
 * Caps owned by the harness: every native call runs on its own single-thread executor with a hard timeout; a timeout halts the
 * process (a hung native call cannot be cancelled safely), exactly like CodeSwitchAcceptanceTest. Each test class also keeps a
 * wall-clock budget and stops starting new work when it is spent.
 */
object DualHarness {
    const val TAG = "DualDiag"
    const val CALL_TIMEOUT_S = 120L
    const val CONSTRUCT_TIMEOUT_S = 150L
    const val CLEANUP_TIMEOUT_S = 60L
    const val CLASS_BUDGET_S = 540L

    fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    fun threads() = Runtime.getRuntime().availableProcessors().coerceAtMost(4)

    fun halt(stage: String): Nothing {
        Log.e(TAG, "NATIVE TIMEOUT at $stage; halting process; later work unobserved")
        Runtime.getRuntime().halt(2); throw IllegalStateException("unreachable")
    }

    /** Runs [block] on its own thread with a hard timeout. [onTimeout] may cancel native work before the process halts. */
    fun <T> timed(stage: String, seconds: Long = CALL_TIMEOUT_S, onTimeout: () -> Unit = {}, block: () -> T): T {
        val ex = Executors.newSingleThreadExecutor()
        val f = ex.submit(Callable { block() })
        try { return f.get(seconds, TimeUnit.SECONDS) }
        catch (e: TimeoutException) { onTimeout(); ex.shutdownNow(); halt(stage) }
        catch (e: Exception) { ex.shutdownNow(); throw AssertionError("$stage failed: ${e.cause ?: e}", e) }
        finally { ex.shutdownNow() }
    }

    /** 16 kHz mono PCM16 of an existing fixture, integrity-checked against CodeSwitchAcceptanceTest.FIXTURES. */
    fun fixtureShorts(id: String): ShortArray {
        val fx = CodeSwitchAcceptanceTest.FIXTURES.first { it.id == id }
        val wav = InstrumentationRegistry.getInstrumentation().context.assets.open("voice/codeswitch/${fx.asset}").use { it.readBytes() }
        check(fx.sha == sha256(wav)) { "Fixture integrity: ${fx.asset}" }
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var off = 12; var rate = -1; var ch = -1; var bits = -1; var fmt = -1; var start = -1; var size = 0
        while (off + 8 <= wav.size) {
            val tag = String(wav, off, 4); val len = buf.getInt(off + 4)
            if (tag == "fmt ") { fmt = buf.getShort(off + 8).toInt() and 0xffff; ch = buf.getShort(off + 10).toInt() and 0xffff; rate = buf.getInt(off + 12); bits = buf.getShort(off + 22).toInt() and 0xffff }
            if (tag == "data") { start = off + 8; size = len }
            off += 8 + len + (len % 2)
        }
        check(fmt == 1 && ch == 1 && rate == 16000 && bits == 16 && start >= 0 && size > 0) { "PCM mono 16k 16-bit: ${fx.asset}" }
        buf.position(start)
        return ShortArray(size / 2) { buf.short }
    }
    fun toFloats(s: ShortArray) = FloatArray(s.size) { s[it] / 32768f }
    fun pcmSha(s: ShortArray): String {
        val b = ByteBuffer.allocate(s.size * 2).order(ByteOrder.LITTLE_ENDIAN); s.forEach { b.putShort(it) }
        return sha256(b.array())
    }
}

/**
 * LAB-ONLY diagnostic: the same bundled weights and the same call shapes DiaryRecognizer uses, but each engine can be run on the
 * same window independently. It is a separate class so the shipped DiaryRecognizer is untouched. The loading code below mirrors
 * DiaryRecognizer's constructor (manifest-pinned Moonshine files, Whisper via BundledSpeech); keep them in step if that changes.
 * Never run two instances at once (Moonshine's native handle registry is shared).
 */
class DiagnosticEngines(context: Context) : AutoCloseable {
    data class Out(val text: String?, val ms: Double, val failure: String?)
    private var closed = false
    private val handle = BundledSpeech.open(context).also { check(it != 0L) { "Bundled speech could not load" } }
    private val arabic: Transcriber = try {
        val models = linkedMapOf<String, ByteArray>()
        val pins = JSONObject(context.assets.open("speech-ar/manifest.json").bufferedReader().use { it.readText() }).getJSONArray("files")
        check(pins.length() == 8)
        for (i in 0 until pins.length()) {
            val pin = pins.getJSONObject(i); val name = pin.getString("file")
            require(Regex("[a-z_.]+").matches(name))
            val bytes = context.assets.open("speech-ar/$name").use { it.readBytes() }
            check(bytes.size.toLong() == pin.getLong("bytes") && DualHarness.sha256(bytes) == pin.getString("sha256")) { "Bundled Arabic speech failed validation" }
            models[name] = bytes
        }
        try {
            val t = Transcriber(listOf(TranscriberOption("max_tokens_per_second", "13.0"), TranscriberOption("ort_providers", "cpu")))
            try { t.loadFromMemory(models, JNI.MOONSHINE_MODEL_ARCH_TINY_STREAMING); check(t.isLoaded); t }
            catch (e: Throwable) { t.close(); throw e }
        } finally { models.values.forEach { it.fill(0) } }
    } catch (e: Throwable) { WhisperNative.close(handle); throw e }

    /** Same call and same decision as production routing. */
    fun route(samples: FloatArray, threads: Int): LanguageRouter.Route {
        val p = WhisperNative.detectLanguageAmong(handle, samples, threads, LanguageRouter.ALLOWED.toTypedArray()) ?: return LanguageRouter.failure("detect-null")
        if (p.size != LanguageRouter.ALLOWED.size) return LanguageRouter.failure("wrong-size")
        return LanguageRouter.decide(p[0], p[1])
    }
    fun arabicRaw(samples: FloatArray): Out {
        val b = System.nanoTime()
        val t = arabic.transcribeWithoutStreaming(samples, 16000)
        val ms = (System.nanoTime() - b) / 1e6
        if (t == null) return Out(null, ms, "arabic-engine-null")
        if (t.lines.isEmpty() || t.lines.any { !it.isComplete }) return Out(null, ms, "arabic-incomplete")
        return Out(t.text(), ms, null)
    }
    fun englishRaw(samples: FloatArray, threads: Int): Out {
        val b = System.nanoTime()
        val r = WhisperNative.transcribeIn(handle, samples, threads, "en")
        val ms = (System.nanoTime() - b) / 1e6
        return if (r == null) Out(null, ms, "english-engine-null") else Out(String(r, Charsets.UTF_8), ms, null)
    }
    fun cancel() { WhisperNative.cancel(handle) }
    @Synchronized override fun close() {
        if (closed) return
        closed = true; cancel()
        try { arabic.close() } finally { WhisperNative.close(handle) }
    }
}
