package com.saldovault.app

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryRecognizer
import com.saldovault.app.speech.BundledSpeech
import com.saldovault.app.speech.WhisperNative
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Explicit offline diagnostic phase; not a held-out financial or hardware benchmark. */
@RunWith(AndroidJUnit4::class)
class HybridSpeechPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun result(suffix:String):File {
        assertTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,40}").matches(label))
        return File(context.filesDir,"qa-$label-$suffix.json").also { assertFalse("Use a fresh label",it.exists()) }
    }
    private fun pcm(path:String,expected:String):FloatArray {
        val wav=File(context.filesDir,path).readBytes()
        assertEquals(expected,MessageDigest.getInstance("SHA-256").digest(wav).joinToString(""){"%02x".format(it)})
        val b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        require(String(wav,0,4)=="RIFF"&&String(wav,8,4)=="WAVE")
        var offset=12;var format=false
        while(offset+8<=wav.size) {
            val n=b.getInt(offset+4);require(n>=0&&offset+8L+n<=wav.size)
            when(String(wav,offset,4)) {
                "fmt "->{require(n>=16&&b.getShort(offset+8).toInt()==1&&b.getShort(offset+10).toInt()==1&&b.getInt(offset+12)==16000&&b.getShort(offset+22).toInt()==16);format=true}
                "data"->{require(format&&n%2==0);b.position(offset+8);return FloatArray(n/2){b.short/32768f}}
            }
            offset+=8+n+n%2
        }
        error("Missing pinned PCM")
    }
    private val jfk="e970188761c259e25ecbdaff084ceed899aad022e021fd33b8e228982c73aeb5"
    @Test fun assetAndFileNativeReopensPreserveEnglishAndCancellation() {
        val output=result("reopens");val rows=JSONArray()
        val model=File(context.cacheDir,"qa-c7-${java.util.UUID.randomUUID()}.bin")
        val samples=pcm("jfk.wav",jfk)
        try {
            context.assets.open(BundledSpeech.asset).use { input->model.outputStream().use { input.copyTo(it) } }
            assertEquals(BundledSpeech.bytes,model.length())
            val digest=MessageDigest.getInstance("SHA-256")
            model.inputStream().use { input->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)} }
            assertEquals(BundledSpeech.sha,digest.digest().joinToString(""){"%02x".format(it)})
            repeat(6){i->
                val handle=if(i<3)BundledSpeech.open(context)else WhisperNative.open(model.absolutePath)
                assertTrue(handle!=0L)
                try {
                    assertEquals("en",WhisperNative.detectLanguage(handle,samples,2))
                    val bytes=requireNotNull(WhisperNative.transcribe(handle,samples,2))
                    val text=try{String(bytes,Charsets.UTF_8)}finally{bytes.fill(0)}
                    assertTrue(text.isNotBlank())
                    WhisperNative.cancel(handle)
                    assertNull(WhisperNative.detectLanguage(handle,samples,2));assertNull(WhisperNative.transcribe(handle,samples,2))
                    rows.put(JSONObject().put("opening",if(i<3)"asset"else"file").put("transcript",text).put("cancelChecksPassed",true))
                }finally{WhisperNative.close(handle);WhisperNative.close(handle)}
            }
        }finally {
            samples.fill(0f);val removed=!model.exists()||model.delete()
            output.writeText(JSONObject().put("runs",rows).put("temporaryModelRemoved",removed).toString(2));assertTrue(removed)
        }
    }
    @Test fun collectsPinnedClips() {
        val output=result("comparison");val fixtures=JSONArray();val rows=JSONArray()
        for((folder,revision,group) in listOf(
            Triple("codeswitch-eg","1cc5950241e02500c43e39e8f37cce93c2dca5fb","codeswitch"),
            Triple("codeswitch-validation","1cc5950241e02500c43e39e8f37cce93c2dca5fb","codeswitch-validation"),
            Triple("fleurs-ar-eg","70bb2e84b976b7e960aa89f1c648e09c59f894dd","arabic"))) {
            val manifest=JSONObject(File(context.filesDir,"$folder/manifest.json").readText());assertEquals(revision,manifest.getString("revision"))
            val files=manifest.getJSONArray("files");assertEquals(3,files.length())
            for(i in 0 until files.length())fixtures.put(JSONObject(files.getJSONObject(i).toString()).put("folder",folder).put("group",group))
        }
        fixtures.put(JSONObject().put("folder","").put("group","english").put("file","jfk.wav").put("sha256",jfk)
            .put("reference","And so my fellow Americans ask not what your country can do for you ask what you can do for your country"))
        val report=JSONObject().put("scope","Public diagnostic clips; no held-out financial, live partial or ARM acceptance")
            .put("sdk",Build.VERSION.SDK_INT).put("abi",Build.SUPPORTED_ABIS.first()).put("runs",rows)
        var recognizer:DiaryRecognizer?=null
        try {
            val begun=SystemClock.elapsedRealtimeNanos();recognizer=DiaryRecognizer(context)
            report.put("loadMs",(SystemClock.elapsedRealtimeNanos()-begun)/1e6).put("pssAfterLoadKb",Debug.getPss())
            assertNull(recognizer.transcribe(FloatArray(0),2))
            assertNull(recognizer.transcribe(floatArrayOf(Float.NaN),2))
            assertNull(recognizer.transcribe(floatArrayOf(Float.POSITIVE_INFINITY),2))
            assertNull(recognizer.transcribe(FloatArray(16000*120+1),2))
            for(i in 0 until fixtures.length()) {
                val f=fixtures.getJSONObject(i);val path=listOf(f.getString("folder"),f.getString("file")).filter { it.isNotEmpty() }.joinToString("/")
                val samples=pcm(path,f.getString("sha256"))
                try {
                    val started=SystemClock.elapsedRealtimeNanos()
                    val bytes=requireNotNull(recognizer.transcribe(samples,2))
                    val text=try { String(bytes,Charsets.UTF_8) }finally{bytes.fill(0)}
                    rows.put(JSONObject().put("model","integrated").put("file",f.getString("file")).put("group",f.getString("group"))
                        .put("reference",f.getString("reference")).put("transcript",text).put("audioSeconds",samples.size/16000.0)
                        .put("elapsedMs",(SystemClock.elapsedRealtimeNanos()-started)/1e6).put("pssKb",Debug.getPss()).put("reachedEOS",JSONObject.NULL))
                    output.writeText(report.toString(2));assertTrue("Empty integrated output",text.isNotBlank())
                }finally{samples.fill(0f)}
            }
            assertEquals(10,rows.length());recognizer.cancel();assertNull(recognizer.transcribe(floatArrayOf(0f),2))
            report.put("invalidInputAndPrecancelChecksPassed",true)
        }catch(e:Throwable){report.put("failure",e.javaClass.name+": "+e.message);throw e}
        finally { recognizer?.close();recognizer?.close();output.writeText(report.toString(2)) }
    }
    @Test fun cancelsObservedArabicInferenceWithoutReturningText() {
        val output=result("cancellation");val report=JSONObject()
        val manifest=JSONObject(File(context.filesDir,"codeswitch-eg/manifest.json").readText())
        assertEquals("1cc5950241e02500c43e39e8f37cce93c2dca5fb",manifest.getString("revision"))
        val f=manifest.getJSONArray("files").getJSONObject(0)
        val original=pcm("codeswitch-eg/"+f.getString("file"),f.getString("sha256"))
        val samples=FloatArray(original.size*4){original[it%original.size]};original.fill(0f)
        val recognizer=DiaryRecognizer(context);val done=CountDownLatch(1)
        val text=AtomicReference<ByteArray?>();val failure=AtomicReference<Throwable?>()
        val worker=Thread {
            try{text.set(recognizer.transcribe(samples,2))}catch(e:Throwable){failure.set(e)}finally{done.countDown()}
        }.apply { isDaemon=true }
        try {
            worker.start();val deadline=SystemClock.elapsedRealtime()+8000;var observed=false
            while(worker.isAlive&&SystemClock.elapsedRealtime()<deadline) {
                observed=worker.stackTrace.any { it.isNativeMethod&&it.className=="ai.moonshine.voice.JNI"&&it.methodName=="moonshineTranscribeWithoutStreaming" }
                if(observed)break
                SystemClock.sleep(1)
            }
            report.put("observedArabicNativeCall",observed);output.writeText(report.toString(2));assertTrue("Must observe the actual Arabic native call",observed)
            val begun=SystemClock.elapsedRealtimeNanos();recognizer.cancel()
            val cancelMs=(SystemClock.elapsedRealtimeNanos()-begun)/1e6;report.put("cancelMs",cancelMs);assertTrue(cancelMs<2000)
            assertTrue("Native work must finish; timeout is a failure",done.await(15,TimeUnit.SECONDS));assertNull(failure.get());assertNull(text.get())
            report.put("cancelledResultSuppressed",true)
        }catch(e:Throwable){report.put("failure",e.javaClass.name+": "+e.message);throw e}
        finally {
            recognizer.cancel();if(worker.isAlive)worker.join(15000)
            if(!worker.isAlive){recognizer.close();recognizer.close();samples.fill(0f);text.get()?.fill(0);report.put("closed",true)}else report.put("closed",false)
            output.writeText(report.toString(2))
        }
    }
    @Test fun separateInstancesCanLoadInferAndCloseConcurrently() {
        val output=result("concurrent");val report=JSONObject()
        val manifest=JSONObject(File(context.filesDir,"codeswitch-eg/manifest.json").readText())
        assertEquals("1cc5950241e02500c43e39e8f37cce93c2dca5fb",manifest.getString("revision"))
        val f=manifest.getJSONArray("files").getJSONObject(0)
        val samples=pcm("codeswitch-eg/"+f.getString("file"),f.getString("sha256"))
        val first=AtomicReference<DiaryRecognizer?>();val second=AtomicReference<DiaryRecognizer?>()
        val started=CountDownLatch(1);val done=CountDownLatch(2)
        val failure=AtomicReference<Throwable?>()
        val worker=Thread {
            try {
                DiaryRecognizer(context).use { recognizer->
                    first.set(recognizer);started.countDown()
                    repeat(4){val bytes=requireNotNull(recognizer.transcribe(samples,2));try{check(bytes.isNotEmpty())}finally{bytes.fill(0)}}
                }
            }catch(e:Throwable){failure.compareAndSet(null,e)}finally{done.countDown()}
        }.apply{isDaemon=true}
        val observed=java.util.concurrent.atomic.AtomicBoolean(false)
        val otherWorker=Thread {
            try {
                assertTrue(started.await(15,TimeUnit.SECONDS))
                val deadline=SystemClock.elapsedRealtime()+8000
                while(worker.isAlive&&SystemClock.elapsedRealtime()<deadline) {
                    observed.set(worker.stackTrace.any { it.isNativeMethod&&it.className=="ai.moonshine.voice.JNI"&&it.methodName=="moonshineTranscribeWithoutStreaming" })
                    if(observed.get())break
                    SystemClock.sleep(1)
                }
                assertTrue("Must start the second instance during observed Arabic work",observed.get())
                repeat(2){DiaryRecognizer(context).use { other->second.set(other);assertNull(other.transcribe(FloatArray(0),2)) }}
            }catch(e:Throwable){failure.compareAndSet(null,e)}finally{done.countDown()}
        }.apply{isDaemon=true}
        try {
            worker.start();otherWorker.start()
            assertTrue("Concurrent native lifecycles must finish",done.await(45,TimeUnit.SECONDS));assertNull(failure.get())
            report.put("separateInstancesCompleted",true)
        }catch(e:Throwable){report.put("failure",e.javaClass.name+": "+e.message);throw e}
        finally {
            first.get()?.cancel();second.get()?.cancel()
            if(worker.isAlive)worker.join(5000)
            if(otherWorker.isAlive)otherWorker.join(5000)
            val closed=!worker.isAlive&&!otherWorker.isAlive
            if(closed)samples.fill(0f)
            report.put("observedArabicNativeCall",observed.get()).put("closed",closed)
            output.writeText(report.toString(2))
        }
    }
}
