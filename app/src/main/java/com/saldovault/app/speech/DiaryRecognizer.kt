package com.saldovault.app.speech

import android.content.Context
import ai.moonshine.voice.JNI
import ai.moonshine.voice.Transcriber
import ai.moonshine.voice.TranscriberOption
import com.saldovault.core.VoiceNoteLimit
import com.saldovault.core.VoiceText
import com.saldovault.core.EgyptianSpeech
import com.saldovault.core.VoiceDecodePolicy
import android.app.ActivityManager
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** One diary worker owns inference and close; cancellation never waits on its native call. */
class DiaryRecognizer(context:Context, private val compactOnly:Boolean = false, englishOnly:Boolean = false):AutoCloseable {
    companion object {
        // Moonshine's native handle registry is shared across recognizer instances.
        private val arabicRuntime=Any()
    }
    private val cancelled=AtomicBoolean(false)
    private var closed=false
    private val memory = ActivityManager.MemoryInfo().also {
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }
    private val sawt = if (!compactOnly && SawtPack.installed(context)!=null &&
        VoiceDecodePolicy.canAttemptFull(memory.totalMem,memory.availMem,memory.lowMemory)) SawtRecognizer(context) else null
    // Keep the small routing model beside Sawt. Otherwise use the stronger bundled weights.
    private val enhanced = !englishOnly && !compactOnly && sawt==null &&
        VoiceDecodePolicy.canAttemptBilingual(memory.totalMem,memory.availMem,memory.lowMemory)
    private val handle=BundledSpeech.open(context, enhanced).also { check(it!=0L){"Bundled speech could not load"} }
    private val arabic=lazy(LazyThreadSafetyMode.NONE) {
        val models=linkedMapOf<String,ByteArray>()
        val pins=JSONObject(context.assets.open("speech-ar/manifest.json").bufferedReader().use { it.readText() }).getJSONArray("files")
        check(pins.length()==8)
        for(i in 0 until pins.length()) {
            val pin=pins.getJSONObject(i);val name=pin.getString("file")
            require(Regex("[a-z_.]+").matches(name))
            val bytes=context.assets.open("speech-ar/$name").use { it.readBytes() }
            check(bytes.size.toLong()==pin.getLong("bytes")&&MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}==pin.getString("sha256")){"Bundled Arabic speech failed validation"}
            models[name]=bytes
        }
        try {
            synchronized(arabicRuntime) {
                val transcriber=Transcriber(listOf(TranscriberOption("max_tokens_per_second","13.0"),TranscriberOption("ort_providers","cpu")))
                try {
                    transcriber.loadFromMemory(models,JNI.MOONSHINE_MODEL_ARCH_TINY_STREAMING)
                    check(transcriber.isLoaded);transcriber
                }catch(e:Throwable){transcriber.close();throw e}
            }
        }
        finally { models.values.forEach { it.fill(0) } }
    }

    fun transcribe(samples: FloatArray, threads: Int): ByteArray? =
        transcribe(samples, threads, VoiceLanguage.AUTOMATIC)

    @Synchronized internal fun transcribe(samples: FloatArray, threads: Int, mode: VoiceLanguage): ByteArray? {
        if (closed || cancelled.get() || samples.isEmpty() || samples.size > VoiceNoteLimit.maxSamples) return null
        if (samples.any { !it.isFinite() }) return null
        // A constant PCM window contains no speech. Keep the original audio for playback.
        if (samples.all { it == samples[0] }) return byteArrayOf()
        // Give native language detection enough input for short confirmations and amounts.
        val input = if (samples.size < VoiceNoteLimit.sampleRate) samples.copyOf(VoiceNoteLimit.sampleRate) else samples
        try {
            fun consume(bytes: ByteArray?): String = try {
                VoiceText.clean(bytes?.toString(Charsets.UTF_8).orEmpty())
            } finally { bytes?.fill(0) }
            val auto = mode == VoiceLanguage.AUTOMATIC
            val raw = when(mode) {
                // The Egyptian checkpoint uses its Arabic task token for both scripts.
                VoiceLanguage.AUTOMATIC -> if (enhanced) WhisperNative.transcribeWithLanguage(handle,input,threads,true)
                    else WhisperNative.transcribe(handle,input,threads)
                VoiceLanguage.ARABIC -> if (compactOnly || enhanced) WhisperNative.transcribeWithLanguage(handle,input,threads,true) else null
                VoiceLanguage.ENGLISH -> if (sawt==null) WhisperNative.transcribeWithLanguage(handle,input,threads,false) else null
            }
            val first=consume(raw)
            if(cancelled.get())return null
            val useArabic = mode==VoiceLanguage.ARABIC || auto && (
                first.any { it in '\u0600'..'\u06ff' && it.isLetter() } ||
                !first.any { it in 'A'..'Z' || it in 'a'..'z' } && WhisperNative.detectLanguage(handle,input,threads)=="ar")
            if(cancelled.get())return null
            val specialized = consume(sawt?.transcribe(input,threads,useArabic))
            if(cancelled.get())return null
            val best = when {
                specialized.isNotBlank() -> if(auto && VoiceText.mixed(first) && !VoiceText.mixed(specialized))
                    EgyptianSpeech.select(specialized, first) else specialized
                compactOnly || !useArabic || VoiceText.mixed(first) -> first
                else -> EgyptianSpeech.select(first, consume(transcribeArabic(input)))
            }
            if(cancelled.get())return null
            val text = if(best.isNotBlank() || raw!=null) best else {
                if(auto || compactOnly) return null
                consume(WhisperNative.transcribeWithLanguage(handle,input,threads,useArabic) ?: return null)
            }
            if(cancelled.get())return null
            return (if(auto) EgyptianSpeech.bilingual(text) else text).toByteArray(Charsets.UTF_8)
        } finally {
            if (input !== samples) input.fill(0f)
        }
    }

    private fun transcribeArabic(samples: FloatArray): ByteArray? = try {
            synchronized(arabicRuntime) {
                if (cancelled.get()) return@synchronized null
                val result=arabic.value.transcribeWithoutStreaming(samples,16000)
                result?.takeIf { it.lines.isNotEmpty()&&it.lines.all { line->line.isComplete } }
                    ?.text()?.trim()?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
            }
        } catch (_: Exception) { null }
    fun cancel(){cancelled.set(true);sawt?.cancel();WhisperNative.cancel(handle)}
    @Synchronized override fun close() {
        if(closed)return
        closed=true;cancel()
        try {
            sawt?.close()
            if (arabic.isInitialized()) synchronized(arabicRuntime) { arabic.value.close() }
        } finally { WhisperNative.close(handle) }
    }
}
