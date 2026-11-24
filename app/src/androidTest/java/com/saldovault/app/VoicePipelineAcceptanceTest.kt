package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryRecognizer
import com.saldovault.app.speech.WhisperNative
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Delivered-pipeline voice acceptance on a physical device: real READ speech in English
 * and Arabic through the exact delivered DiaryRecognizer path (bundled, hash-pinned
 * whisper for language-detect + non-Arabic; bundled, hash-pinned Moonshine speech-ar
 * models for Arabic) inside the byte-identical delivered fix01 apk.
 *
 * SCOPE LABEL (pre-declared): read-speech core-pipeline smoke ONLY. NOT covered and
 * still open: conversational code-switching, financial-field/amount accuracy,
 * microphone/UI capture path, low-end hardware. Known scoring limitation: Arabic
 * normalization drops digits (only Arabic letters survive), so numeric-content accuracy
 * is not measured here.
 *
 * Thresholds declared BEFORE the first run and not tuned to pass; a failure is a
 * pipeline finding and will be reported, not patched. Raw transcript, normalized
 * reference/hypothesis and all metrics are logged for every fixture (tag VoiceAccept).
 *
 * Fixtures (public; bundled in the TEST apk assets; attribution in assets/voice/ATTRIBUTION.txt):
 *  - voice/jfk-en.wav: whisper.cpp samples/jfk.wav (public-domain JFK audio), 16k mono s16.
 *  - voice/fleurs-ar-{1606,1619,1592}.wav: google/fleurs ar_eg validation, revision
 *    70bb2e84b976b7e960aa89f1c648e09c59f894dd, CC-BY-4.0 (Google, FLEURS dataset).
 */
@RunWith(AndroidJUnit4::class)
class VoicePipelineAcceptanceTest {
    companion object {
        const val TAG="VoiceAccept"
        // Pre-declared thresholds (declared 2026-11-24 before first run; not tuned).
        const val EN_MAX_WER=0.10
        const val AR_MAX_WER=0.40
        const val AR_MAX_CER=0.25
        const val AR_MIN_COVERAGE=0.60
        const val CONTROL_MIN_FAIL_WER=0.50

        val AR_FIXTURES=listOf(
            Triple("fleurs-ar-1606.wav","840a3d0bba8b8734b526935015ce62c7771538e039c65c0b24a803dd22d58d8b","قام البرتغاليون بتدميرها وإعادة بنائها تحت اسم كازا برانكا فقط ليهجروها بعد زلزال 1755"),
            Triple("fleurs-ar-1619.wav","0af4eb4ee0f7b77f8c8c0abe6a11310b1d7caf8d468706227b7c38e53aeecdfe","ومع هذا فمعظم الإشارات يتم التعبير عنها باللغة الكاتالونية لأنها وبموجب القانون تعتبر اللغة الرسمية الأولى"),
            Triple("fleurs-ar-1592.wav","271f9f6f76c54992288d4bbb8a1f1cdec81d502acb801e99d65deae1d81e370c","عندما سافرت إلى الخارج في البداية ربما كان الناس صبورين ومتفهمين مع العلم أن المسافرين في بلد جديد بحاجة إلى التكيف")
        )
        const val EN_REFERENCE="And so my fellow Americans ask not what your country can do for you ask what you can do for your country"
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

    // ---------- Normalization ----------
    // NOTE: digits are dropped (Arabic-letter-only whitelist); numeric accuracy is out of scope.
    private fun normalizeArabic(text:String)=text
        .replace(Regex("[ً-ْٰ]"),"")
        .replace(Regex("[^\u0621-\u064A ]")," ")
        .replace(Regex("[أإآ]"),"ا")
        .replace("ة","ه").replace("ى","ي")
        .replace(Regex("\\s+")," ").trim()
    private fun normalizeEnglish(text:String)=text.lowercase()
        .replace(Regex("[^a-z0-9 ]")," ")
        .replace(Regex("\\s+")," ").trim()

    // ---------- Ordered metrics: WER, CER, coverage ----------
    private data class Metrics(val wer:Double,val cer:Double,val coverage:Double,
        val refWords:List<String>,val hypWords:List<String>,val refNorm:String,val hypNorm:String)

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

    private fun score(reference:String,hypothesis:String,normalize:(String)->String):Metrics {
        val refNorm=normalize(reference);val hypNorm=normalize(hypothesis)
        val refWords=refNorm.split(' ').filter{it.isNotEmpty()}
        val hypWords=hypNorm.split(' ').filter{it.isNotEmpty()}
        val wer=if(refWords.isEmpty()) 1.0 else levenshtein(refWords,hypWords).toDouble()/refWords.size
        val refChars=refNorm.replace(" ","").toList().map{it.toString()}
        val hypChars=hypNorm.replace(" ","").toList().map{it.toString()}
        val cer=if(refChars.isEmpty()) 1.0 else levenshtein(refChars,hypChars).toDouble()/refChars.size
        val refContent=refWords.filter{it.length>=4}.toSet()
        val coverage=if(refContent.isEmpty()) 0.0 else refContent.intersect(hypWords.toSet()).size.toDouble()/refContent.size
        return Metrics(wer,cer,coverage,refWords,hypWords,refNorm,hypNorm)
    }

    // ---------- Scorer controls over the ACTUAL fixture references ----------
    @Test fun scorerControlsOverActualReferences() {
        fun words(s:String,n:(String)->String)=n(s).split(' ').filter{it.isNotEmpty()}
        // Arabic: each actual reference must pass exact, and each failure mode must fail.
        for((asset,_,ref) in AR_FIXTURES) {
            val exact=score(ref,ref,this::normalizeArabic)
            assertEquals("$asset exact-reference control",0.0,exact.wer,1e-9)
            assertEquals("$asset exact-reference CER",0.0,exact.cer,1e-9)
            assertEquals("$asset exact-reference coverage",1.0,exact.coverage,1e-9)
            val empty=score(ref,"",this::normalizeArabic)
            assertEquals("$asset empty control",1.0,empty.wer,1e-9)
            val refWs=words(ref,this::normalizeArabic)
            val reversed=score(ref,refWs.reversed().joinToString(" "),this::normalizeArabic)
            assertTrue("$asset canned all-reference word soup must fail (WER ${reversed.wer})",
                reversed.wer>=CONTROL_MIN_FAIL_WER)
            Log.i(TAG,"control $asset exact=0 empty=1 soupWER=${reversed.wer}")
        }
        // Cross-fixture: each reference scored against a DIFFERENT actual reference must fail.
        for(i in AR_FIXTURES.indices) {
            val other=AR_FIXTURES[(i+1)%AR_FIXTURES.size]
            val cross=score(AR_FIXTURES[i].third,other.third,this::normalizeArabic)
            assertTrue("cross-fixture ${AR_FIXTURES[i].first} vs ${other.first} must fail (WER ${cross.wer})",
                cross.wer>=CONTROL_MIN_FAIL_WER)
            Log.i(TAG,"control cross ${AR_FIXTURES[i].first} vs ${other.first} wer=${cross.wer}")
        }
        // Unrelated Arabic text must fail each reference.
        val unrelated="ذهب الطفل الى المدرسه في الصباح الباكر وقرا الدرس مع زملائه ثم عاد الى البيت"
        for((asset,_,ref) in AR_FIXTURES) {
            val m=score(ref,unrelated,this::normalizeArabic)
            assertTrue("$asset unrelated control must fail (WER ${m.wer})",m.wer>=CONTROL_MIN_FAIL_WER)
        }
        // English: exact passes; the former canned marker phrase alone must FAIL.
        val exactEn=score(EN_REFERENCE,EN_REFERENCE,this::normalizeEnglish)
        assertEquals(0.0,exactEn.wer,1e-9)
        val canned=score(EN_REFERENCE,"fellow country",this::normalizeEnglish)
        assertTrue("canned English marker phrase must fail (WER ${canned.wer})",canned.wer>=CONTROL_MIN_FAIL_WER)
        Log.i(TAG,"control en exact=0 cannedWER=${canned.wer}")
    }

    // ---------- English through the delivered whisper path ----------
    @Test fun englishReadSpeechThroughDeliveredWhisper() {
        val samples=loadWav("jfk-en.wav","e39623e2c5d0e0013ab265d1e751c8aedae412ace9de5ab811d561ca9c9b57e1")
        assertEquals(176000,samples.size)
        DiaryRecognizer(InstrumentationRegistry.getInstrumentation().targetContext).use { recognizer->
            val raw=requireNotNull(recognizer.transcribe(samples,2)){"Delivered pipeline returned null for English speech"}
            val hyp=String(raw)
            val m=score(EN_REFERENCE,hyp,this::normalizeEnglish)
            Log.i(TAG,"EN raw=$hyp")
            Log.i(TAG,"EN refNorm=${m.refNorm}")
            Log.i(TAG,"EN hypNorm=${m.hypNorm}")
            Log.i(TAG,"EN wer=${m.wer} cer=${m.cer} coverage=${m.coverage}")
            assertTrue("English WER ${m.wer} > $EN_MAX_WER; hyp=${m.hypNorm}",m.wer<=EN_MAX_WER)
        }
    }

    // ---------- Arabic through the delivered Moonshine path ----------
    @Test fun arabicReadSpeechRoutesAndTranscribesThroughDeliveredMoonshine() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        // Routing precondition: DiaryRecognizer.transcribe branches deterministically on
        // language=="ar" (source: if(language=="ar") Moonshine else whisper; no fallback),
        // so detectLanguage must say "ar" per clip. Open/detect/close per fixture so no
        // two whisper handles overlap.
        val decoded=AR_FIXTURES.map { (asset,sha,ref)->Triple(asset,loadWav(asset,sha),ref) }
        for((asset,samples,_) in decoded) {
            val handle=com.saldovault.app.speech.BundledSpeech.open(context)
            val language=try { WhisperNative.detectLanguage(handle,samples,2) } finally { WhisperNative.close(handle) }
            Log.i(TAG,"routing $asset -> $language")
            assertEquals("Arabic fixture must route to Arabic: $asset -> $language","ar",language)
        }
        DiaryRecognizer(context).use { recognizer->
            for((asset,samples,reference) in decoded) {
                val raw=requireNotNull(recognizer.transcribe(samples,2)){"Delivered pipeline returned null for Arabic speech: $asset"}
                val hyp=String(raw)
                val m=score(reference,hyp,this::normalizeArabic)
                Log.i(TAG,"AR $asset raw=$hyp")
                Log.i(TAG,"AR $asset refNorm=${m.refNorm}")
                Log.i(TAG,"AR $asset hypNorm=${m.hypNorm}")
                Log.i(TAG,"AR $asset wer=${m.wer} cer=${m.cer} coverage=${m.coverage}")
                assertTrue("$asset WER ${m.wer} > $AR_MAX_WER; hyp=${m.hypNorm}",m.wer<=AR_MAX_WER)
                assertTrue("$asset CER ${m.cer} > $AR_MAX_CER; hyp=${m.hypNorm}",m.cer<=AR_MAX_CER)
                assertTrue("$asset coverage ${m.coverage} < $AR_MIN_COVERAGE; hyp=${m.hypNorm}",m.coverage>=AR_MIN_COVERAGE)
            }
        }
    }
}
