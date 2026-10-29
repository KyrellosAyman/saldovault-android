package com.saldovault.app

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

/** Explicit public English fixture comparison, never bilingual or device-performance acceptance. */
@RunWith(AndroidJUnit4::class)
class SmallSpeechModelPhase {
    @Test fun recordsArabicReadSpeechForAccuracyEvaluation() {
        recordComparison("fleurs-ar-eg","70bb2e84b976b7e960aa89f1c648e09c59f894dd","arabic",
            "Three read-Arabic samples, execution and transcript collection only; no financial-field or conversational code-switch acceptance")
    }
    @Test fun recordsEgyptianEnglishSamplesForAccuracyEvaluation() {
        recordComparison("codeswitch-eg","1cc5950241e02500c43e39e8f37cce93c2dca5fb","codeswitch",
            "Three public labelled Egyptian/English clips; no financial-field, spontaneous-diary or low-end hardware acceptance")
    }
    @Test fun recordsAdditionalEgyptianEnglishSamplesForAccuracyEvaluation() {
        recordComparison("codeswitch-validation","1cc5950241e02500c43e39e8f37cce93c2dca5fb","codeswitch-validation",
            "Three additional public Egyptian/English clips selected before inference; training exclusion and financial-field acceptance unknown")
    }
    private fun recordComparison(folder:String,revision:String,label:String,scope:String) {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val root=File(context.filesDir,folder)
        val manifest=JSONObject(File(root,"manifest.json").readText())
        assertEquals(revision,manifest.getString("revision"))
        val report=JSONObject().put("scope",scope)
            .put("sdk",Build.VERSION.SDK_INT).put("abi",Build.SUPPORTED_ABIS.first()).put("runs",JSONArray())
        val arguments=InstrumentationRegistry.getArguments()
        val evaluation=arguments.getString("evaluationLabel")?:"dev13"
        require(Regex("[a-z0-9-]{1,40}").matches(evaluation))
        val names=arguments.getString("evaluationModels")?.split(',')?:listOf("ggml-tiny-q5_1.bin","ggml-base-q5_1.bin")
        val hashes=mapOf(
            "ggml-tiny-q5_1.bin" to "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
            "ggml-base-q5_1.bin" to "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
            "ggml-base-q8_0.bin" to "c577b9a86e7e048a0b7eada054f4dd79a56bbfa911fbdacf900ac5b567cbb7d9",
            "ggml-small-q3_k.bin" to "bbca38a3114b8420c0383783d56ef840e8dd3a69ef7a0de1698ab5aa45a2da1f")
        require(names.isNotEmpty()&&names.distinct().size==names.size&&names.all { it in hashes })
        val result=File(context.filesDir,"qa-$evaluation-small-speech-$label.json")
        try {
            for(name in names) {
                val digest=MessageDigest.getInstance("SHA-256")
                File(context.filesDir,name).inputStream().use { input->val chunk=ByteArray(65536);while(true){val count=input.read(chunk);if(count<0)break;digest.update(chunk,0,count)} }
                assertEquals("Pinned evaluation model",hashes.getValue(name),digest.digest().joinToString(""){"%02x".format(it)})
                val handle=WhisperNative.open(File(context.filesDir,name).absolutePath)
                assertTrue("Native model load failed: $name",handle!=0L)
                try {
                    val files=manifest.getJSONArray("files")
                    for(i in 0 until files.length()) {
                        val fixture=files.getJSONObject(i);val wav=File(root,fixture.getString("file")).readBytes()
                        assertEquals(fixture.getString("sha256"),MessageDigest.getInstance("SHA-256").digest(wav).joinToString(""){"%02x".format(it)})
                        val buffer=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
                        var offset=12;var start=-1;var size=0
                        while(offset+8<=wav.size) {
                            val length=buffer.getInt(offset+4);require(length>=0&&offset+8L+length<=wav.size)
                            if(String(wav,offset,4)=="data"){start=offset+8;size=length;break}
                            offset+=8+length+(length%2)
                        }
                        assertTrue(start>=0);buffer.position(start)
                        val samples=FloatArray(size/2){buffer.short/32768f}
                        try {
                            val begun=SystemClock.elapsedRealtimeNanos()
                            val text=String(requireNotNull(WhisperNative.transcribe(handle,samples,2)))
                            report.getJSONArray("runs").put(JSONObject().put("model",name).put("file",fixture.getString("file"))
                                .put("reference",fixture.getString("reference")).put("transcript",text).put("audioSeconds",samples.size/16000.0)
                                .put("elapsedMs",(SystemClock.elapsedRealtimeNanos()-begun)/1e6))
                            result.writeText(report.toString(2))
                            assertTrue("Empty native output: $name",text.isNotBlank())
                        }finally { samples.fill(0f);wav.fill(0) }
                    }
                }finally { WhisperNative.close(handle) }
            }
        }finally { result.writeText(report.toString(2)) }
    }
    @Test fun quantizedMultilingualModelsTranscribePublicEnglishFixture() {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val wav=File(context.filesDir,"jfk.wav").readBytes()
        fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        assertEquals("e970188761c259e25ecbdaff084ceed899aad022e021fd33b8e228982c73aeb5",hash(wav))
        val buffer=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var offset=12;var start=-1;var size=0
        while(offset+8<=wav.size) {
            val chunkSize=buffer.getInt(offset+4)
            require(chunkSize>=0&&offset+8L+chunkSize<=wav.size)
            if(String(wav,offset,4)=="data"){start=offset+8;size=chunkSize;break}
            offset+=8+chunkSize+(chunkSize%2)
        }
        assertTrue(start>=0);buffer.position(start)
        val samples=FloatArray(size/2){buffer.short/32768f}
        assertEquals(176000,samples.size)
        val rows=JSONArray()
        val report=JSONObject().put("scope","Public English JNI smoke only; no Egyptian Arabic, mixed-language, financial-field or low-end hardware acceptance")
            .put("sdk",Build.VERSION.SDK_INT).put("abi",Build.SUPPORTED_ABIS.first()).put("audioSeconds",samples.size/16000.0).put("models",rows)
        val result=File(context.filesDir,"qa-dev13-small-speech.json")
        try {
            for((name,expected) in listOf(
                "ggml-tiny-q5_1.bin" to "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7",
                "ggml-base-q5_1.bin" to "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"
            )) {
                val model=File(context.filesDir,name)
                assertEquals("Stage the pinned multilingual model",expected,model.inputStream().use { stream->
                    val digest=MessageDigest.getInstance("SHA-256");val chunk=ByteArray(65536)
                    while(true){val count=stream.read(chunk);if(count<0)break;digest.update(chunk,0,count)}
                    digest.digest().joinToString(""){"%02x".format(it)}
                })
                val row=JSONObject().put("model",name).put("bytes",model.length()).put("runs",JSONArray())
                rows.put(row);result.writeText(report.toString(2))
                val opened=SystemClock.elapsedRealtimeNanos();val handle=WhisperNative.open(model.absolutePath)
                row.put("loadMs",(SystemClock.elapsedRealtimeNanos()-opened)/1e6)
                assertTrue("Native model load failed: $name",handle!=0L)
                try {
                    repeat(3) { run->
                        val begun=SystemClock.elapsedRealtimeNanos()
                        val text=String(requireNotNull(WhisperNative.transcribe(handle,samples,2)))
                        val elapsedMs=(SystemClock.elapsedRealtimeNanos()-begun)/1e6
                        val markers=text.contains("fellow",true)&&text.contains("country",true)
                        row.getJSONArray("runs").put(JSONObject().put("run",run+1).put("elapsedMs",elapsedMs)
                            .put("realTimeFactor",elapsedMs/(samples.size/16.0)).put("nativeHeapBytes",Debug.getNativeHeapAllocatedSize())
                            .put("pssKb",Debug.getPss()).put("transcript",text).put("expectedEnglishMarkers",markers))
                        result.writeText(report.toString(2))
                        assertTrue("English smoke markers missing: $name: $text",markers)
                    }
                }finally { WhisperNative.close(handle);result.writeText(report.toString(2)) }
            }
        }finally { samples.fill(0f);wav.fill(0);result.writeText(report.toString(2)) }
    }
}
