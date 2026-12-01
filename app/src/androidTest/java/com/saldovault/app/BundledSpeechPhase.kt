package com.saldovault.app

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.PortableBackup
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** Explicit fixture phase; real bundled JNI inference, not bilingual financial acceptance. */
@RunWith(AndroidJUnit4::class)
class BundledSpeechPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun fixturePcm(path:String="jfk.wav",sha:String="e970188761c259e25ecbdaff084ceed899aad022e021fd33b8e228982c73aeb5"):ByteArray {
        val wav=File(context.filesDir,path).readBytes()
        try {
            assertEquals(sha,MessageDigest.getInstance("SHA-256").digest(wav).joinToString(""){"%02x".format(it)})
            val buffer=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);var offset=12
            while(offset+8<=wav.size) {
                val n=buffer.getInt(offset+4);require(n>=0&&offset+8L+n<=wav.size)
                if(String(wav,offset,4)=="data")return wav.copyOfRange(offset+8,offset+8+n)
                offset+=8+n+(n%2)
            }
            error("Missing public fixture PCM")
        }finally{wav.fill(0)}
    }
    @Test fun exportPublicEnglishAudioForSeparateMinifiedReleaseResume()=exportPublicAudio(false)
    @Test fun exportPublicMixedAudioForSeparateMinifiedReleaseResume()=exportPublicAudio(true)
    private fun exportPublicAudio(mixed:Boolean):Unit=runBlocking {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        System.loadLibrary("sqlcipher")
        val name="bundled-fixture-${UUID.randomUUID()}.db";val session=UUID.randomUUID().toString()
        val db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){79})).build()
        val repo=VaultRepository(db)
        val pcm=if(mixed) {
            val manifest=JSONObject(File(context.filesDir,"codeswitch-eg/manifest.json").readText())
            assertEquals("1cc5950241e02500c43e39e8f37cce93c2dca5fb",manifest.getString("revision"))
            val first=manifest.getJSONArray("files").getJSONObject(0)
            fixturePcm("codeswitch-eg/"+first.getString("file"),first.getString("sha256"))
        }else fixturePcm()
        var archive:File?=null
        try {
            if(!mixed)assertEquals(352000,pcm.size)
            repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.dao.document(DocumentRow(session,"voice",JSONObject().put("status","interrupted").put("startedAt",System.currentTimeMillis()).put("transcript","").toString()))
            (if(mixed)listOf(0 to pcm.size)else listOf(0 to 256000,224000 to 352000)).forEachIndexed { sequence,(start,end)->
                val chunk=pcm.copyOfRange(start,end);val file=File(context.noBackupFilesDir,"voice/$session/$sequence.pcm.aes");file.parentFile!!.mkdirs()
                try{file.writeBytes(DeviceSecrets(context).seal(chunk))}finally{chunk.fill(0)}
                repo.dao.document(DocumentRow("chunk:$session:$sequence","voicechunk",JSONObject().put("session",session).put("sequence",sequence).put("path",file.absolutePath).put("status","queued").put("startSample",start/2).put("overlapSamples",if(sequence==0)0 else 16000).put("newSamples",(end-start)/2-if(sequence==0)0 else 16000).toString()))
            }
            archive=PortableBackup(context,repo).create("Synthetic recovery 2026".toCharArray(),true)
            val target=File(context.filesDir,if(mixed)"qa-c7-public-mixed.svbackup"else"qa-dev14-public-english.svbackup");assertFalse("Preserve existing exported fixture",target.exists());archive.copyTo(target)
            assertTrue(target.length()>52)
        }finally{pcm.fill(0);archive?.delete();db.close();context.deleteDatabase(name);File(context.noBackupFilesDir,"voice/$session").deleteRecursively()}
    }
    @Test fun apkAssetTranscribesOfflineWithoutInstalledRecognitionFile() {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val installed=File(context.noBackupFilesDir,"models")
        assertFalse("No recognition model may be staged outside the APK",installed.listFiles().orEmpty().any { it.name.startsWith("ggml-base") })
        assertFalse(context.filesDir.listFiles().orEmpty().any { it.name.startsWith("ggml-base") })
        context.assets.openFd(BundledSpeech.asset).use { assertEquals(BundledSpeech.bytes,it.length) }
        val useVendoredFixture=InstrumentationRegistry.getArguments().getString("publicAudioFixture")=="vendored"
        val pcm=if(useVendoredFixture)fixturePcm("jfk-vendored.wav","59dfb9a4acb36fe2a2affc14bacbee2920ff435cb13cc314a08c13f66ba7860e")else fixturePcm()
        val buffer=ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val samples=FloatArray(pcm.size/2){buffer.short/32768f}
        val begun=SystemClock.elapsedRealtimeNanos();val handle=BundledSpeech.open(context);assertTrue(handle!=0L)
        try {
            val text=String(requireNotNull(WhisperNative.transcribe(handle,samples,2)))
            File(context.filesDir,"qa-dev14-bundled-speech.json").writeText(JSONObject().put("scope","Bundled APK English JNI smoke; not bilingual financial or ARM performance acceptance")
                .put("modelSha256",BundledSpeech.sha).put("loadAndInferenceMs",(SystemClock.elapsedRealtimeNanos()-begun)/1e6).put("transcript",text).toString(2))
            assertTrue(text,text.contains("fellow",true)&&text.contains("country",true))
            WhisperNative.cancel(handle);assertNull(WhisperNative.transcribe(handle,samples,2))
        }finally{WhisperNative.close(handle);WhisperNative.close(handle);samples.fill(0f);pcm.fill(0)}
        assertEquals(0L,WhisperNative.openAsset(context.assets,"missing-model.bin"))
        assertFalse(installed.listFiles().orEmpty().any { it.name.startsWith("ggml-base") })
    }
}
