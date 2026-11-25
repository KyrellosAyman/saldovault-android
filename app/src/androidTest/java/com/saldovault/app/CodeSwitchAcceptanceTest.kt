package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryRecognizer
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
 * Code-switch and dialect-variety acceptance through the delivered DiaryRecognizer path.
 *
 * FIXTURES: 20 SYNTHETIC single-voice clips from Gemini TTS (one voice per clip), generated from tts-fixture-spec-v2.json.
 * Requested accents (Egyptian, Gulf, MSA, British, American) come from the style prompt only. They are NOT verified,
 * NOT human-validated and NOT human code-switching. Results measure how the pipeline handles mixed-language and
 * variety-styled synthetic audio, not real-speaker accuracy. Each clip is 16 kHz mono PCM16, whole utterance in one window.
 *
 * SCORING (CodeSwitchScorer, pure JVM, own controls in c00): whole-token matching, exact decimal amount
 * (112.50 does not accept 112, 50 does not match 150/250/500/50.75/fifty-five), every required word group needed.
 * Latin words must come back in Latin script. Known expectation stated BEFORE the run: DiaryRecognizer routes the whole window to
 * ONE branch (Arabic -> Moonshine Arabic only), so English words inside Arabic-routed clips may be lost.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class CodeSwitchAcceptanceTest {
    data class Fx(val asset:String,val sha:String,val id:String,val variety:String,val voice:String)
    companion object {
        const val TAG="CodeSwitch"
        const val CONSTRUCT_TIMEOUT_S=150L
        const val TRANSCRIBE_TIMEOUT_S=120L
        const val CLEANUP_TIMEOUT_S=60L
        const val PRODUCTION_WINDOW=144000
        val FIXTURES=listOf(
        Fx("eg-ar-en-1.wav","537cbde62d5258d3765fd37b604642a49d84455f2604fda46b006a1bc09cc89c","eg-ar-en-1","Egyptian Arabic, ar-dominant","Zubenelgenubi"),
        Fx("eg-ar-en-2.wav","1ff31c536df71b7d3fcded2ebb707387d1441697fdc7e477a937bbbaf81acc50","eg-ar-en-2","Egyptian Arabic, ar-dominant","Sulafat"),
        Fx("eg-ar-en-3.wav","f472c599a2a76217f2b3680ada50aedd43842b01965a540bfe1983cd2aef4898","eg-ar-en-3","Egyptian Arabic, ar-dominant","Achird"),
        Fx("eg-en-ar-1.wav","7aaa7318cde86c77d19e393ca12ebd14f8fd1d7b443124d954e2bb3cdf3c5615","eg-en-ar-1","Egyptian speaker, en-dominant","Achird"),
        Fx("eg-en-ar-2.wav","cd44d290143fe5c3db02a813cae143c7c61a014224f98e64ec7d289c89c3ada1","eg-en-ar-2","Egyptian speaker, en-dominant","Sulafat"),
        Fx("eg-en-ar-3.wav","748729dca12abb7a886b089e753b55bf13f13d1055ad3a3188ab3470e6e74c1d","eg-en-ar-3","Egyptian speaker, en-dominant","Zubenelgenubi"),
        Fx("msa-ar-en-1.wav","c86cb6e7f029449f3065b2dda51477fe6766142bcd5b2fe9b3f1c41ebcbee5a2","msa-ar-en-1","MSA/Fusha, ar-dominant","Charon"),
        Fx("msa-ar-en-2.wav","391964b217cb38bdb5aa21c638e72aa9c541fb0dad1887a2fc8aac47421d7453","msa-ar-en-2","MSA/Fusha, ar-dominant","Erinome"),
        Fx("msa-en-ar-1.wav","7403962ca4e4baa1511c6f7622a353499fbae1681c01cd68f3f9b5be4b7f66b9","msa-en-ar-1","MSA speaker, en-dominant","Charon"),
        Fx("gulf-ar-en-1.wav","a9791f80912ea51dd53ca0b0881ec5fa21745e2ff726dfb75687ae5208fd6ee1","gulf-ar-en-1","Gulf/Khaleeji Arabic, ar-dominant","Orus"),
        Fx("gulf-ar-en-2.wav","a4ddc05a35d25b1a80a53b8553a2473cfdb51105998c0cefef046e2ad9cc7e5a","gulf-ar-en-2","Gulf/Khaleeji Arabic, ar-dominant","Aoede"),
        Fx("gulf-en-ar-1.wav","2793a87746b480a5c5ffae9ad461aeb022cb78e55ed62955d662732649daa238","gulf-en-ar-1","Gulf speaker, en-dominant","Orus"),
        Fx("gb-en-1.wav","faf3eab95a59ec40fcc49ca932fa967fb403da89688f85b62ff09b2650e750cb","gb-en-1","British English","Algieba"),
        Fx("gb-en-2.wav","d517d763a37e785ce8106fac51f26ca9bc60c95e6f1e022163b0208b4aa1203c","gb-en-2","British English","Vindemiatrix"),
        Fx("gb-en-3.wav","4c7ba686b1a240738c531c3f839e1bf797f50c4c112a9bab70e83a1fb608f5c1","gb-en-3","British English","Schedar"),
        Fx("us-en-1.wav","dfc9a9e69b468f56c59296d3198f99aa57298da6acca8edafb5398af18bb2ad3","us-en-1","American English","Achird"),
        Fx("us-en-2.wav","4eae7041dc0219e8f62553e0910dc79a2ada9ba5068d24b45e96efa7c5941a4a","us-en-2","American English","Kore"),
        Fx("us-en-3.wav","cf1a60f73be1ff442b46c4746b86ff9a938b9bf7708e9b4342319c11b502ac3c","us-en-3","American English","Puck"),
        Fx("ctrl-ar-pure.wav","efbc97f929ab50ceccf42277c947e69d1bf87ed2e9ba2c24165b82ce4e93ff1b","ctrl-ar-pure","CONTROL pure Egyptian Arabic amount","Sulafat"),
        Fx("ctrl-en-pure.wav","20dddb6d0cb0d1111a1272abe9094703cc3f257e42e18dd881888563a96cb3d7","ctrl-en-pure","CONTROL pure American English amount","Achird")
        )
        val sharedRecognizer=AtomicReference<DiaryRecognizer?>()
        val outputs=java.util.concurrent.ConcurrentHashMap<String,String>()
        val routes=java.util.concurrent.ConcurrentHashMap<String,String>()
    }
    private fun sha256(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
    private fun threads()=Runtime.getRuntime().availableProcessors().coerceAtMost(4)
    private fun halt(stage:String):Nothing {
        Log.e(TAG,"NATIVE TIMEOUT at $stage; halting process; later tests unobserved")
        Runtime.getRuntime().halt(2);throw IllegalStateException("unreachable")
    }
    private fun loadWav(fx:Fx):FloatArray {
        val wav=InstrumentationRegistry.getInstrumentation().context.assets.open("voice/codeswitch/${fx.asset}").use{it.readBytes()}
        assertEquals("Fixture integrity: ${fx.asset}",fx.sha,sha256(wav))
        val buf=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF","RIFF",String(wav,0,4));assertEquals("WAVE","WAVE",String(wav,8,4))
        var off=12;var rate=-1;var ch=-1;var bits=-1;var fmt=-1;var start=-1;var size=0
        while(off+8<=wav.size) {
            val id=String(wav,off,4);val len=buf.getInt(off+4)
            if(id=="fmt "){fmt=buf.getShort(off+8).toInt() and 0xffff;ch=buf.getShort(off+10).toInt() and 0xffff;rate=buf.getInt(off+12);bits=buf.getShort(off+22).toInt() and 0xffff}
            if(id=="data"){start=off+8;size=len}
            off+=8+len+(len%2)
        }
        assertTrue("PCM mono 16k 16-bit: ${fx.asset} fmt=$fmt ch=$ch rate=$rate bits=$bits",fmt==1&&ch==1&&rate==16000&&bits==16&&start>=0&&size>0)
        buf.position(start)
        val samples=FloatArray(size/2){buf.short/32768f}
        assertTrue("whole utterance fits one production window: ${fx.asset} ${samples.size}",samples.size<=PRODUCTION_WINDOW)
        Log.i(TAG,"fixture ${fx.asset} samples=${samples.size} seconds=${samples.size/16000.0} variety=${fx.variety} voice=${fx.voice} sha=${fx.sha}")
        return samples
    }

    @Test fun c00_scorerControls() {
        assertEquals("fixture/expectation sets match",FIXTURES.map{it.id},CodeSwitchExpectations.ALL.map{it.id})
        val bad=CodeSwitchScorer.controls(CodeSwitchExpectations.ALL)
        bad.forEach{Log.e(TAG,"CONTROL FAILURE $it")}
        assertTrue("scorer controls failed: $bad",bad.isEmpty())
        Log.i(TAG,"c00 scorer controls passed over ${FIXTURES.size} fixtures")
    }

    @Test fun c01_construct() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val ex=Executors.newSingleThreadExecutor()
        val f=ex.submit(Callable {val b=System.nanoTime();val r=DiaryRecognizer(ctx);Log.i(TAG,"constructMs=${(System.nanoTime()-b)/1e6}");r})
        val r=try{f.get(CONSTRUCT_TIMEOUT_S,TimeUnit.SECONDS)}catch(e:TimeoutException){ex.shutdownNow();halt("construct")}
            catch(e:Exception){ex.shutdownNow();throw AssertionError("construct failed: ${e.cause}",e)}
        ex.shutdownNow()
        sharedRecognizer.set(r)
    }

    @Test fun c02_eg_ar_en_1() = runFixture(0)
    @Test fun c03_eg_ar_en_2() = runFixture(1)
    @Test fun c04_eg_ar_en_3() = runFixture(2)
    @Test fun c05_eg_en_ar_1() = runFixture(3)
    @Test fun c06_eg_en_ar_2() = runFixture(4)
    @Test fun c07_eg_en_ar_3() = runFixture(5)
    @Test fun c08_msa_ar_en_1() = runFixture(6)
    @Test fun c09_msa_ar_en_2() = runFixture(7)
    @Test fun c10_msa_en_ar_1() = runFixture(8)
    @Test fun c11_gulf_ar_en_1() = runFixture(9)
    @Test fun c12_gulf_ar_en_2() = runFixture(10)
    @Test fun c13_gulf_en_ar_1() = runFixture(11)
    @Test fun c14_gb_en_1() = runFixture(12)
    @Test fun c15_gb_en_2() = runFixture(13)
    @Test fun c16_gb_en_3() = runFixture(14)
    @Test fun c17_us_en_1() = runFixture(15)
    @Test fun c18_us_en_2() = runFixture(16)
    @Test fun c19_us_en_3() = runFixture(17)
    @Test fun c20_ctrl_ar_pure() = runFixture(18)
    @Test fun c21_ctrl_en_pure() = runFixture(19)

    /** After valid fixtures, a failed detection must not leave or reuse the previous route. NaN samples make detection return null. */
    @Test fun c97_failedDetectionNeverReusesPriorRoute() {
        val r=sharedRecognizer.get()?:throw AssertionError("c01 did not complete")
        val valid=loadWav(FIXTURES.first{it.id=="gb-en-3"})
        val ex=Executors.newSingleThreadExecutor()
        val f=ex.submit(Callable {
            r.transcribe(valid,threads())
            val first=r.lastRoute
            val bad=FloatArray(16000){Float.NaN}
            val out=r.transcribe(bad,threads())
            Triple(first,out,r.lastRoute)
        })
        val (first,out,after)=try{f.get(TRANSCRIBE_TIMEOUT_S,TimeUnit.SECONDS)}catch(e:TimeoutException){r.cancel();ex.shutdownNow();halt("c97")}
            catch(e:Exception){ex.shutdownNow();throw AssertionError("c97 failed: ${e.cause}",e)}
        ex.shutdownNow()
        assertNotNull("valid window produced a route",first)
        assertTrue("valid window routed (not FAILURE): $first",first!!.branch!=com.saldovault.core.LanguageRouter.Branch.FAILURE)
        assertNull("invalid audio returns no transcript",out)
        assertNotNull("failed call records a failure route",after)
        assertEquals(com.saldovault.core.LanguageRouter.Branch.FAILURE,after!!.branch)
        assertEquals("detect-null",after.reason)
        assertNotSame("prior route must not be reused",first,after)
    }

    /**
     * Corpus-specific check, separate from the scorer: flags letters outside Arabic and Latin scripts in the fixture
     * outputs (for example Greek or Cyrillic) and Persian-only Arabic-script letters, none of which these fixtures should
     * produce. It is NOT a general proof that Arabic output is valid. Runs after c02..c21 and before c99.
     */
    @Test fun c98_scriptSanityAndRouteLog() {
        assertEquals("every fixture produced an output record (c02..c21 must have run)",FIXTURES.map{it.id}.toSet(),outputs.keys.toSet())
        assertEquals("every fixture logged a route",FIXTURES.map{it.id}.toSet(),routes.keys.toSet())
        // Every fixture is expected to be recognized, so a missing/null route or a FAILURE route is a defect, not a route.
        val unrouted=routes.filterValues{it!="ARABIC"&&it!="ENGLISH"}
        assertTrue("fixtures without a usable route: $unrouted",unrouted.isEmpty())
        val persianOnly=setOf('\u06CC','\u06AF','\u067E','\u0686','\u0698') // ی گ پ چ ژ
        val bad=outputs.filter{(_,t)->t.any{ch->ch.isLetter()&&!(ch in 'a'..'z'||ch in 'A'..'Z'||(ch in '\u0600'..'\u06FF'&&ch !in persianOnly))}}
        Log.i(TAG,"SCRIPT-SANITY unexpectedScripts=${bad.keys.sorted()}")
        assertTrue("unexpected script letters in: ${bad.keys.sorted()}",bad.isEmpty())
    }

    @Test fun c99_cleanup() {
        val r=sharedRecognizer.get()?:throw AssertionError("c01 did not complete")
        val ex=Executors.newSingleThreadExecutor()
        val f=ex.submit(Callable {r.close();true})
        try{f.get(CLEANUP_TIMEOUT_S,TimeUnit.SECONDS)}catch(e:TimeoutException){ex.shutdownNow();halt("cleanup")}
        catch(e:Exception){ex.shutdownNow();throw AssertionError("cleanup failed: ${e.cause}",e)}
        ex.shutdownNow()
    }

    private fun runFixture(index:Int) {
        val fx=FIXTURES[index];val expect=CodeSwitchExpectations.ALL[index]
        assertEquals(fx.id,expect.id)
        val r=sharedRecognizer.get()?:throw AssertionError("c01 construct did not complete; ${fx.asset} unobserved")
        val window=loadWav(fx)
        val ex=Executors.newSingleThreadExecutor()
        Log.i(TAG,"BEFORE ${fx.id} variety=${fx.variety} script=${expect.script}")
        val f=ex.submit(Callable {
            val b=System.nanoTime()
            val bytes=r.transcribe(window,threads())
            val ms=(System.nanoTime()-b)/1e6
            val text=bytes?.let{String(it,Charsets.UTF_8)}?:""
            val route=r.lastRoute
            Log.i(TAG,"ROUTE ${fx.id} branch=${route?.branch} ar=${route?.arProb} en=${route?.enProb} margin=${route?.margin} ambiguous=${route?.ambiguous} reason=${route?.reason}")
            routes[fx.id]=route?.branch?.name?:"MISSING"
            Log.i(TAG,"AFTER ${fx.id} transcribeMs=$ms textLen=${text.length}")
            text
        })
        val text=try{f.get(TRANSCRIBE_TIMEOUT_S,TimeUnit.SECONDS)}catch(e:TimeoutException){r.cancel();ex.shutdownNow();halt(fx.id)}
            catch(e:Exception){ex.shutdownNow();throw AssertionError("${fx.id} transcribe failed: ${e.cause}",e)}
        ex.shutdownNow()
        Log.i(TAG,"RAW ${fx.id} variety=${fx.variety} text=${DualHarness.esc(text)}")
        outputs[fx.id]=text
        val s=CodeSwitchScorer.score(expect,text)
        val latinGone=expect.english.isNotEmpty()&&s.missingEnglish.isNotEmpty()&&text.none{it in 'a'..'z'||it in 'A'..'Z'}
        Log.i(TAG,"SCORE ${fx.id} pass=${s.pass} missingEnglish=${s.missingEnglish} missingArabic=${s.missingArabic} amountOk=${s.amountOk} amountExpected=${expect.amountValue} noLatinInOutput=$latinGone")
        assertTrue("${fx.id} output blank",text.isNotBlank())
        assertTrue("${fx.id} missing English ${s.missingEnglish} in: $text",s.missingEnglish.isEmpty())
        assertTrue("${fx.id} missing Arabic ${s.missingArabic} in: $text",s.missingArabic.isEmpty())
        assertTrue("${fx.id} amount ${expect.amountValue} not preserved in: $text",s.amountOk)
    }
}
