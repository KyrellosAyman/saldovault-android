package com.saldovault.app.speech

import android.content.Context
import ai.moonshine.voice.JNI
import ai.moonshine.voice.Transcriber
import ai.moonshine.voice.TranscriberOption
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** One diary worker owns inference and close; cancellation never waits on its native call. */
class DiaryRecognizer(context:Context):AutoCloseable {
    companion object {
        // Moonshine's native handle registry is shared across recognizer instances.
        private val arabicRuntime=Any()
    }
    private val cancelled=AtomicBoolean(false)
    private var closed=false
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

    @Synchronized fun transcribe(samples:FloatArray,threads:Int):ByteArray? {
        if(closed||cancelled.get())return null
        val language=WhisperNative.detectLanguage(handle,samples,threads)?:return null
        if(cancelled.get())return null
        val preferred=if(language=="ar") try {
            synchronized(arabicRuntime) {
                if(cancelled.get())return null
                val result=arabic.value.transcribeWithoutStreaming(samples,16000)
                result?.takeIf { it.lines.isNotEmpty()&&it.lines.all { line->line.isComplete } }
                    ?.text()?.trim()?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
            }
        }catch(_:Exception){null}else null
        if(cancelled.get()){ preferred?.fill(0);return null }
        val result=preferred?:WhisperNative.transcribe(handle,samples,threads)?:return null
        if(cancelled.get()){result.fill(0);return null}
        return result
    }
    fun cancel(){cancelled.set(true);WhisperNative.cancel(handle)}
    @Synchronized override fun close() {
        if(closed)return
        closed=true;cancel()
        try { if(arabic.isInitialized())synchronized(arabicRuntime){arabic.value.close()} }finally{WhisperNative.close(handle)}
    }
}
