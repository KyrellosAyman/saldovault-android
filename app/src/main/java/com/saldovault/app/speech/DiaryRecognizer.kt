package com.saldovault.app.speech

import android.content.Context
import ai.moonshine.voice.JNI
import ai.moonshine.voice.Transcriber
import ai.moonshine.voice.TranscriberOption
import com.saldovault.core.VoiceNoteLimit
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** One diary worker owns inference and close; cancellation never waits on its native call. */
class DiaryRecognizer(context:Context, private val compactOnly:Boolean = false):AutoCloseable {
    companion object {
        // Moonshine's native handle registry is shared across recognizer instances.
        private val arabicRuntime=Any()
    }
    private val cancelled=AtomicBoolean(false)
    private var closed=false
    private val sawt = if (compactOnly) null else SawtRecognizer(context)
    private val handle=BundledSpeech.open(context).also { check(it!=0L){"Bundled speech could not load"} }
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
            // A lightweight preview/recovery pass must never load the multi-gigabyte model.
            if (compactOnly) {
                val result = when (mode) {
                    VoiceLanguage.AUTOMATIC -> WhisperNative.transcribe(handle, input, threads)
                    VoiceLanguage.ARABIC -> WhisperNative.transcribeWithLanguage(handle, input, threads, arabic = true)
                    VoiceLanguage.ENGLISH -> WhisperNative.transcribeWithLanguage(handle, input, threads, arabic = false)
                }
                if (cancelled.get()) { result?.fill(0); return null }
                return result
            }
            // The dedicated Sawt decoders accept a single target language. Decode
            // automatic windows with the multilingual model first, retaining both scripts.
            // For single-language utterances keep the high-accuracy dedicated decoder.
            val multilingual = if (mode == VoiceLanguage.AUTOMATIC)
                WhisperNative.transcribe(handle, input, threads) else null
            if (cancelled.get()) { multilingual?.fill(0); return null }
            val scripts = multilingual?.toString(Charsets.UTF_8).orEmpty()
            val mixed = hasBothScripts(scripts)
            val useArabic = mode == VoiceLanguage.ARABIC ||
                mode == VoiceLanguage.AUTOMATIC && (scripts.any { it in '\u0600'..'\u06ff' && it.isLetter() } ||
                    !scripts.any { it in 'A'..'Z' || it in 'a'..'z' } && WhisperNative.detectLanguage(handle, input, threads) == "ar")
            if (cancelled.get()) { multilingual?.fill(0); return null }
            val nativeResult = sawt?.transcribe(input, threads, useArabic)
            if (cancelled.get()) { nativeResult?.fill(0); multilingual?.fill(0); return null }
            // Sawt is trained for code-switched speech with its Arabic language token.
            // Prefer its output when both scripts survive; fall back to the multilingual
            // candidate when the stronger model transliterates the entire utterance.
            val preferred = when {
                mixed && nativeResult != null && !hasBothScripts(nativeResult.toString(Charsets.UTF_8)) -> {
                    nativeResult.fill(0)
                    multilingual
                }
                nativeResult != null -> nativeResult
                mixed -> multilingual
                useArabic -> transcribeArabic(input)
                else -> null
            }
            if (cancelled.get()) { preferred?.fill(0); multilingual?.fill(0); return null }
            val result = preferred ?: when (mode) {
                VoiceLanguage.ARABIC -> WhisperNative.transcribeWithLanguage(handle, input, threads, arabic = true)
                VoiceLanguage.ENGLISH -> WhisperNative.transcribeWithLanguage(handle, input, threads, arabic = false)
                VoiceLanguage.AUTOMATIC -> multilingual
            } ?: return null
            if (result !== multilingual) multilingual?.fill(0)
            if (cancelled.get()) { result.fill(0); return null }
            return result
        } finally {
            if (input !== samples) input.fill(0f)
        }
    }

    private fun hasBothScripts(text: String): Boolean =
        text.any { it in '\u0600'..'\u06ff' && it.isLetter() } &&
            text.any { it in 'A'..'Z' || it in 'a'..'z' }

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
