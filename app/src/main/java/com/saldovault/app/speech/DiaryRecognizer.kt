package com.saldovault.app.speech

import android.content.Context
import android.util.Log
import com.saldovault.core.LanguageRouter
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
    private val arabic=try {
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
    }catch(e:Throwable){WhisperNative.close(handle);throw e}

    /**
     * Route of the most recent transcribe call: probabilities and branch, or a failure code. Never audio or text.
     * Cleared at the start of every call and set on every exit path, so a failed call can never show a prior route.
     */
    @Volatile var lastRoute:LanguageRouter.Route?=null
        private set

    private fun failed(code:String):ByteArray? {
        lastRoute=LanguageRouter.failure(code)
        Log.i("DiaryRoute","branch=FAILURE reason=$code")
        return null
    }

    @Synchronized fun transcribe(samples:FloatArray,threads:Int):ByteArray? {
        lastRoute=null
        if(closed)return failed("closed")
        if(cancelled.get())return failed("cancelled")
        val probabilities=WhisperNative.detectLanguageAmong(handle,samples,threads,LanguageRouter.ALLOWED.toTypedArray())?:return failed("detect-null")
        if(probabilities.size!=LanguageRouter.ALLOWED.size)return failed("wrong-size")
        val route=LanguageRouter.decide(probabilities[0],probabilities[1]);lastRoute=route
        Log.i("DiaryRoute","branch=${route.branch} ar=${route.arProb} en=${route.enProb} margin=${route.margin} ambiguous=${route.ambiguous} reason=${route.reason}")
        if(route.branch==LanguageRouter.Branch.FAILURE)return null
        if(cancelled.get())return failed("cancelled")
        val result=if(route.branch==LanguageRouter.Branch.ARABIC) synchronized(arabicRuntime) {
            if(cancelled.get())return failed("cancelled")
            val transcript=arabic.transcribeWithoutStreaming(samples,16000)?:return failed("arabic-engine-null")
            if(transcript.lines.isEmpty()||transcript.lines.any { !it.isComplete })return failed("arabic-incomplete")
            transcript.text().toByteArray(Charsets.UTF_8)
        }else WhisperNative.transcribeIn(handle,samples,threads,"en")?:return failed("english-engine-null")
        if(cancelled.get()){result.fill(0);return failed("cancelled")}
        return result
    }
    fun cancel(){cancelled.set(true);WhisperNative.cancel(handle)}
    @Synchronized override fun close() {
        if(closed)return
        closed=true;cancel()
        try { synchronized(arabicRuntime){arabic.close()} }finally{WhisperNative.close(handle)}
    }
}
