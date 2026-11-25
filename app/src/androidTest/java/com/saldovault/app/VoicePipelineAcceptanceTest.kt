package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryRecognizer
import com.saldovault.app.speech.WhisperNative
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

/**
 * Delivered-pipeline voice diagnostic v6, after v2 found
 * detectLanguage null on read Arabic speech with an Adreno Vulkan shader-link failure in
 * logcat, and a 20-minute silent stall in the English test bounded to
 * constructor -> first transcript.
 *
 * STAGE LADDER (fixed order, minimal native calls):
 *  - t01 pure-JVM scorer controls over the ACTUAL references (cannot be starved).
 *  - t02 routing probes: WhisperNative.detectLanguage on the FIRST window of every
 *    fixture, strict "ar"/"en" expectations, no fail-fast, BEFORE/AFTER markers per call.
 *  - t03 timed DiaryRecognizer construction with BEFORE/AFTER markers (separates whisper
 *    open + Moonshine load from any later inference stage).
 *  - t04 ONE Arabic end-to-end window through the delivered DiaryRecognizer (detect +
 *    the Moonshine Arabic branch exactly once).
 *  - t05 ONE English end-to-end window (jfk-en first window; detect + whisper transcribe).
 *  - t06 recognizer cleanup (close) under its own watchdog; a hang halts as incomplete.
 *
 * v6 runs against a CPU-backend CANDIDATE app binary (explicit use_gpu=false at native
 * context creation), not the previously delivered binary. A pass is a bounded diagnostic of
 * that candidate, not full matched-reference quality acceptance.
 *
 * WINDOW PROVENANCE (labeled): windows are bounded SYNTHETIC <=9s blind slices
 * (144000 samples, the DiaryAudio byte cap), sliced at sample boundaries, NOT formed by
 * the production VAD. They match the production input contract in size, rate and format
 * only; they are not production-identical VAD output.
 *
 * TIMEOUT POLICY : each native probe, INCLUDING its cleanup close,
 * runs inside an independent watchdog (bounded future.get). On timeout the engine is
 * cancelled via WhisperNative.cancel / DiaryRecognizer.cancel (abort_callback inside
 * whisper_full; the shared_ptr owner keeps the active call safe) and then ABANDONED:
 * the watchdog halts the whole test process with Runtime.halt WITHOUT waiting for
 * cleanup, because cancel/shutdownNow does not preempt a driver hang and
 * DiaryRecognizer.close shares the @Synchronized monitor with transcribe and can block
 * forever. A halt is a FAILED/INCOMPLETE outcome with later stages unobserved, never a
 * PASS.
 *
 * The Moonshine runtime (DiaryRecognizer.arabicRuntime) is process-global, so fresh
 * DiaryRecognizer instances are not isolation for the Arabic path; v6 therefore makes at
 * most ONE Moonshine inference call in the whole run.
 *
 * THREADS: Runtime.availableProcessors().coerceAtMost(4), matching
 * DiaryService's minOf(4, cores), computed live.
 *
 * Worst-case native time: 4x90s routing + 150s constructor + 2x180s end-to-end + 60s
 * cleanup = 15.5m, plus fixture loading and startup, inside the 20m instrumentation cap.
 *
 * SCOPE LABEL (pre-declared): read-speech core-pipeline smoke ONLY. Still open:
 * conversational code-switching, financial-field/amount accuracy, microphone/UI capture,
 * low-end hardware. Limitations: Arabic normalization drops digits; windows are blind
 * slices, not VAD output; t04 scores a partial clip against the full reference, so its
 * metrics are DIAGNOSTIC ONLY and the pre-declared full-clip thresholds
 * (AR WER<=0.40, CER<=0.25, coverage>=0.60) are NOT asserted there. t04 asserts only
 * end-to-end completion with non-empty output. Fixtures unchanged from the reviewed
 * manifest (attribution: assets/voice/ATTRIBUTION.txt).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class VoicePipelineAcceptanceTest {
    companion object {
        const val TAG="VoiceAccept"
        const val CONTROL_MIN_FAIL_WER=0.50
        const val PRODUCTION_WINDOW=144000   // samples; DiaryAudio contract max 288000 bytes
        const val ROUTING_TIMEOUT_S=90L
        const val CONSTRUCT_TIMEOUT_S=150L
        const val TRANSCRIBE_TIMEOUT_S=180L
        const val CLEANUP_TIMEOUT_S=60L

        val AR_FIXTURES=listOf(
            Triple("fleurs-ar-1606.wav","840a3d0bba8b8734b526935015ce62c7771538e039c65c0b24a803dd22d58d8b","قام البرتغاليون بتدميرها وإعادة بنائها تحت اسم كازا برانكا فقط ليهجروها بعد زلزال 1755"),
            Triple("fleurs-ar-1619.wav","0af4eb4ee0f7b77f8c8c0abe6a11310b1d7caf8d468706227b7c38e53aeecdfe","ومع هذا فمعظم الإشارات يتم التعبير عنها باللغة الكاتالونية لأنها وبموجب القانون تعتبر اللغة الرسمية الأولى"),
            Triple("fleurs-ar-1592.wav","271f9f6f76c54992288d4bbb8a1f1cdec81d502acb801e99d65deae1d81e370c","عندما سافرت إلى الخارج في البداية ربما كان الناس صبورين ومتفهمين مع العلم أن المسافرين في بلد جديد بحاجة إلى التكيف")
        )
        const val EN_FIXTURE_SHA="e39623e2c5d0e0013ab265d1e751c8aedae412ace9de5ab811d561ca9c9b57e1"

        // Carries the t03-constructed recognizer into t04 (JUnit makes a fresh class
        // instance per test method). Abandoned engines are never closed.
        val sharedRecognizer=AtomicReference<DiaryRecognizer?>()
    }

    // ---------- WAV loading with strict container validation ----------
    private fun sha256(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}

    private fun loadWav(asset:String,expectedSha:String):FloatArray {
        val wav=InstrumentationRegistry.getInstrumentation().context.assets.open("voice/$asset").use{it.readBytes()}
        assertEquals("Fixture integrity: $asset",expectedSha,sha256(wav))
        require(wav.size>=44){"WAV too small: $asset"}
        assertEquals("RIFF magic: $asset","RIFF",String(wav,0,4))
        assertEquals("WAVE magic: $asset","WAVE",String(wav,8,4))
        val buffer=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF declared size: $asset",wav.size-8,buffer.getInt(4))
        var offset=12;var fmtSeen=false;var audioFormat=-1;var channels=-1;var sampleRate=-1;var bits=-1
        var byteRate=-1;var blockAlign=-1;var start=-1;var size=0
        while(offset+8<=wav.size) {
            val id=String(wav,offset,4);val length=buffer.getInt(offset+4)
            require(length>=0&&offset+8L+length<=wav.size){"Bad chunk in $asset"}
            if(id=="fmt ") {
                assertTrue("fmt length >= 16: $asset",length>=16)
                audioFormat=buffer.getShort(offset+8).toInt() and 0xffff
                channels=buffer.getShort(offset+10).toInt() and 0xffff
                sampleRate=buffer.getInt(offset+12)
                byteRate=buffer.getInt(offset+16)
                blockAlign=buffer.getShort(offset+20).toInt() and 0xffff
                bits=buffer.getShort(offset+22).toInt() and 0xffff
                fmtSeen=true
            }
            if(id=="data"){start=offset+8;size=length}
            offset+=8+length+(length%2)
        }
        assertTrue("fmt chunk: $asset",fmtSeen)
        assertEquals("PCM required: $asset",1,audioFormat)
        assertEquals("mono required: $asset",1,channels)
        assertEquals("16kHz required: $asset",16000,sampleRate)
        assertEquals("byteRate 32000 required: $asset",32000,byteRate)
        assertEquals("blockAlign 2 required: $asset",2,blockAlign)
        assertEquals("16-bit required: $asset",16,bits)
        assertTrue("data chunk: $asset",start>=0&&size>0&&size%2==0)
        buffer.position(start)
        val samples=FloatArray(size/2){buffer.short/32768f}
        val seconds=samples.size/16000.0
        assertTrue("duration in (1s,40s): $asset was ${seconds}s",seconds>1.0&&seconds<40.0)
        Log.i(TAG,"fixture $asset bytes=${wav.size} samples=${samples.size} seconds=$seconds sha=$expectedSha")
        return samples
    }

    private fun productionWindows(samples:FloatArray):List<FloatArray> {
        val out=ArrayList<FloatArray>()
        var i=0
        while(i<samples.size) {
            val end=minOf(i+PRODUCTION_WINDOW,samples.size)
            out.add(samples.copyOfRange(i,end))
            i=end
        }
        return out
    }

    private fun productionThreads()=Runtime.getRuntime().availableProcessors().coerceAtMost(4)

    // ---------- Normalization (digits dropped; numeric accuracy out of scope) ----------
    private fun normalizeArabic(text:String)=text
        .replace(Regex("[ً-ْٰ]"),"")
        .replace(Regex("[^\u0621-\u064A ]")," ")
        .replace(Regex("[أإآ]"),"ا")
        .replace("ة","ه").replace("ى","ي")
        .replace(Regex("\\s+")," ").trim()

    // ---------- Ordered metrics: WER, CER, coverage ----------
    private data class Metrics(val wer:Double,val cer:Double,val coverage:Double,val refNorm:String,val hypNorm:String)

    private fun levenshtein(a:List<String>,b:List<String>):Int {
        if(a.isEmpty())return b.size; if(b.isEmpty())return a.size
        var prev=IntArray(b.size+1){it}
        for(i in 1..a.size) {
            val cur=IntArray(b.size+1);cur[0]=i
            for(j in 1..b.size) {
                val cost=if(a[i-1]==b[j-1])0 else 1
                cur[j]=minOf(prev[j]+1,cur[j-1]+1,prev[j-1]+cost)
            }
            prev=cur
        }
        return prev[b.size]
    }

    private fun score(reference:String,hypothesis:String):Metrics {
        val refNorm=normalizeArabic(reference);val hypNorm=normalizeArabic(hypothesis)
        val refWords=refNorm.split(' ').filter{it.isNotEmpty()}
        val hypWords=hypNorm.split(' ').filter{it.isNotEmpty()}
        val wer=if(refWords.isEmpty()) 1.0 else levenshtein(refWords,hypWords).toDouble()/refWords.size
        val refChars=refNorm.replace(" ","").toList().map{it.toString()}
        val hypChars=hypNorm.replace(" ","").toList().map{it.toString()}
        val cer=if(refChars.isEmpty()) 1.0 else levenshtein(refChars,hypChars).toDouble()/refChars.size
        val refContent=refWords.filter{it.length>=4}.toSet()
        val coverage=if(refContent.isEmpty()) 0.0 else refContent.intersect(hypWords.toSet()).size.toDouble()/refContent.size
        return Metrics(wer,cer,coverage,refNorm,hypNorm)
    }

    // ---------- Native timeout policy: cancel, abandon (never close live JNI), halt ----------
    private fun nativeTimeout(stage:String):Nothing {
        Log.e(TAG,"NATIVE TIMEOUT at $stage; engine cancelled+abandoned; halting process so later tests are unobserved")
        Runtime.getRuntime().halt(2)
        throw IllegalStateException("unreachable")
    }

    // ---------- t01: scorer controls (pure JVM; cannot be starved) ----------
    @Test fun t01_scorerControlsOverActualReferences() {
        fun words(s:String)=normalizeArabic(s).split(' ').filter{it.isNotEmpty()}
        for((asset,_,ref) in AR_FIXTURES) {
            assertEquals("$asset exact-reference",0.0,score(ref,ref).wer,1e-9)
            assertEquals("$asset exact-reference CER",0.0,score(ref,ref).cer,1e-9)
            assertEquals("$asset exact-reference coverage",1.0,score(ref,ref).coverage,1e-9)
            assertEquals("$asset empty",1.0,score(ref,"").wer,1e-9)
            val soup=score(ref,words(ref).reversed().joinToString(" "))
            assertTrue("$asset canned word soup must fail (WER ${soup.wer})",soup.wer>=CONTROL_MIN_FAIL_WER)
        }
        for(i in AR_FIXTURES.indices) {
            val other=AR_FIXTURES[(i+1)%AR_FIXTURES.size]
            val cross=score(AR_FIXTURES[i].third,other.third)
            assertTrue("cross-fixture ${AR_FIXTURES[i].first} vs ${other.first} must fail (WER ${cross.wer})",cross.wer>=CONTROL_MIN_FAIL_WER)
        }
        val unrelated="ذهب الطفل الى المدرسه في الصباح الباكر وقرا الدرس مع زملائه ثم عاد الى البيت"
        for((asset,_,ref) in AR_FIXTURES) {
            val m=score(ref,unrelated)
            assertTrue("$asset unrelated must fail (WER ${m.wer})",m.wer>=CONTROL_MIN_FAIL_WER)
        }
        Log.i(TAG,"t01 scorer controls passed")
    }

    // ---------- t02: routing probes on the first bounded window of EVERY fixture ----------
    @Test fun t02_routingProbesBoundedWindows() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val results=LinkedHashMap<String,String>()
        // Arabic fixtures first (the failing path in v2), English last.
        val probes=AR_FIXTURES.map{it.first to it.second}.toMutableList()
        probes.add("jfk-en.wav" to EN_FIXTURE_SHA)
        for((asset,sha) in probes) {
            val window=productionWindows(loadWav(asset,sha)).first()
            val handleRef=AtomicReference(0L)
            val executor=Executors.newSingleThreadExecutor()
            Log.i(TAG,"BEFORE t02 open+detect $asset windowSamples=${window.size} threads=${productionThreads()}")
            // Whole probe INCLUDING cleanup close runs under the watchdog.
            val future=executor.submit(Callable {
                val openBegin=System.nanoTime()
                val handle=com.saldovault.app.speech.BundledSpeech.open(context)
                handleRef.set(handle)
                val openMs=(System.nanoTime()-openBegin)/1e6
                Log.i(TAG,"AFTER t02 open $asset openMs=$openMs")
                val detectBegin=System.nanoTime()
                Log.i(TAG,"BEFORE t02 detect $asset")
                val language=WhisperNative.detectLanguage(handle,window,productionThreads())
                val detectMs=(System.nanoTime()-detectBegin)/1e6
                Log.i(TAG,"AFTER t02 detect $asset detectMs=$detectMs result=$language")
                WhisperNative.close(handle)   // cleanup inside the watchdog bound
                language?:"null"
            })
            val result=try { future.get(ROUTING_TIMEOUT_S,TimeUnit.SECONDS) }
            catch(e:TimeoutException) {
                handleRef.get().takeIf{it!=0L}?.let{WhisperNative.cancel(it)}   // abort flag only; watchdog halts without waiting on cleanup
                executor.shutdownNow()
                nativeTimeout("t02 routing $asset")
            }
            catch(e:Exception) {
                executor.shutdownNow()
                throw AssertionError("t02 routing $asset stage failed: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message}",e)
            }
            executor.shutdownNow()
            results[asset]=result
        }
        Log.i(TAG,"t02 routing table: $results")
        val arabicOk=AR_FIXTURES.all{results[it.first]=="ar"}
        val englishOk=results["jfk-en.wav"]=="en"
        assertTrue("routing table: $results",arabicOk&&englishOk)
    }

    // ---------- t03: timed DiaryRecognizer construction (whisper open + Moonshine load) ----------
    @Test fun t03_constructorTimed() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val executor=Executors.newSingleThreadExecutor()
        Log.i(TAG,"BEFORE t03 construct DiaryRecognizer")
        val future=executor.submit(Callable {
            val begun=System.nanoTime()
            val recognizer=DiaryRecognizer(context)
            val constructMs=(System.nanoTime()-begun)/1e6
            Log.i(TAG,"AFTER t03 construct DiaryRecognizer constructMs=$constructMs")
            recognizer
        })
        val recognizer=try { future.get(CONSTRUCT_TIMEOUT_S,TimeUnit.SECONDS) }
        catch(e:TimeoutException) {
            executor.shutdownNow()
            // Constructor may be stuck inside native load with no handle to cancel; halt.
            nativeTimeout("t03 constructor")
        }
        catch(e:Exception) {
            executor.shutdownNow()
            throw AssertionError("t03 constructor stage failed: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message}",e)
        }
        executor.shutdownNow()
        sharedRecognizer.set(recognizer)
    }

    // ---------- t04: ONE end-to-end window — fleurs-ar-1606 through the delivered path ----------
    @Test fun t04_arabicOneWindowEndToEnd() {
        val recognizer=sharedRecognizer.get()
            ?:throw AssertionError("t03 constructor stage did not complete; t04 unobserved")
        val (asset,sha,reference)=AR_FIXTURES[0]
        val window=productionWindows(loadWav(asset,sha)).first()
        val executor=Executors.newSingleThreadExecutor()
        Log.i(TAG,"BEFORE t04 transcribe $asset windowSamples=${window.size} threads=${productionThreads()}")
        val future=executor.submit(Callable {
            val begun=System.nanoTime()
            val bytes=recognizer.transcribe(window,productionThreads())
            val txMs=(System.nanoTime()-begun)/1e6
            val text=bytes?.let{String(it)}?:""
            Log.i(TAG,"AFTER t04 transcribe $asset transcribeMs=$txMs textLen=${text.length}")
            text
        })
        val text=try { future.get(TRANSCRIBE_TIMEOUT_S,TimeUnit.SECONDS) }
        catch(e:TimeoutException) {
            recognizer.cancel()    // abort flag only; the recognizer is abandoned, never closed
            executor.shutdownNow()
            nativeTimeout("t04 transcribe")
        }
        catch(e:Exception) {
            executor.shutdownNow()
            throw AssertionError("t04 transcribe stage failed: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message}",e)
        }
        executor.shutdownNow()
        Log.i(TAG,"AR $asset single-window raw=${DualHarness.esc(text)}")
        val m=score(reference,text)
        Log.i(TAG,"AR $asset DIAGNOSTIC single-window metrics refNorm=${DualHarness.esc(m.refNorm)}")
        Log.i(TAG,"AR $asset DIAGNOSTIC single-window metrics hypNorm=${DualHarness.esc(m.hypNorm)}")
        Log.i(TAG,"AR $asset DIAGNOSTIC single-window wer=${m.wer} cer=${m.cer} coverage=${m.coverage} (partial window vs full reference; pre-declared full-clip thresholds NOT asserted)")
        assertTrue("$asset end-to-end produced empty output",text.isNotBlank())
    }

    // ---------- t05: ONE English end-to-end window through the delivered path ----------
    @Test fun t05_englishOneWindowEndToEnd() {
        val recognizer=sharedRecognizer.get()
            ?:throw AssertionError("t03 constructor stage did not complete; t05 unobserved")
        val window=productionWindows(loadWav("jfk-en.wav",EN_FIXTURE_SHA)).first()
        val executor=Executors.newSingleThreadExecutor()
        Log.i(TAG,"BEFORE t05 transcribe jfk-en.wav windowSamples=${window.size} threads=${productionThreads()}")
        val future=executor.submit(Callable {
            val begun=System.nanoTime()
            val bytes=recognizer.transcribe(window,productionThreads())
            val txMs=(System.nanoTime()-begun)/1e6
            val text=bytes?.let{String(it)}?:""
            Log.i(TAG,"AFTER t05 transcribe jfk-en.wav transcribeMs=$txMs textLen=${text.length}")
            text
        })
        val text=try { future.get(TRANSCRIBE_TIMEOUT_S,TimeUnit.SECONDS) }
        catch(e:TimeoutException) {
            recognizer.cancel()
            executor.shutdownNow()
            nativeTimeout("t05 transcribe")
        }
        catch(e:Exception) {
            executor.shutdownNow()
            throw AssertionError("t05 transcribe stage failed: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message}",e)
        }
        executor.shutdownNow()
        Log.i(TAG,"EN jfk-en.wav DIAGNOSTIC single-window raw=${DualHarness.esc(text)} (partial window; no WER asserted)")
        assertTrue("jfk-en.wav end-to-end produced empty output",text.isNotBlank())
    }

    // ---------- t06: cleanup under its own watchdog ----------
    @Test fun t06_recognizerCleanupBounded() {
        val recognizer=sharedRecognizer.get()
            ?:throw AssertionError("t03 constructor stage did not complete; t06 unobserved")
        val executor=Executors.newSingleThreadExecutor()
        Log.i(TAG,"BEFORE t06 close DiaryRecognizer")
        val future=executor.submit(Callable {
            val begun=System.nanoTime()
            recognizer.close()
            Log.i(TAG,"AFTER t06 close DiaryRecognizer closeMs=${(System.nanoTime()-begun)/1e6}")
            true
        })
        try { future.get(CLEANUP_TIMEOUT_S,TimeUnit.SECONDS) }
        catch(e:TimeoutException) {
            executor.shutdownNow()
            nativeTimeout("t06 cleanup close")
        }
        catch(e:Exception) {
            executor.shutdownNow()
            throw AssertionError("t06 cleanup stage failed: ${e.cause?.javaClass?.simpleName}: ${e.cause?.message}",e)
        }
        executor.shutdownNow()
    }
}
