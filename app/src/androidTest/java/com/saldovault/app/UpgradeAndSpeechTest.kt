package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.speech.WhisperNative
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.security.MessageDigest

/**
 * Explicit methods are run before/after installation; no release signer is implied.
 *
 * LAB-ONLY: [seedUpgradeMarker] OVERWRITES the stored recovery secret and the privacy/language/theme settings and adds
 * synthetic financial data that is never cleaned up. It must NEVER run against a real user's installation or database.
 * It is skipped unless the instrumentation argument `qaLabOnly=true` is passed, and it refuses to run if the database
 * already holds any account that is not a "qa-" fixture. [verifyUpgradeMarker] only reads.
 * Do not add cleanup that deletes data here, and do not wire this class into any release or shipping workflow.
 */
@RunWith(AndroidJUnit4::class)
class UpgradeAndSpeechTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    @Test fun seedUpgradeMarker()=runBlocking {
        org.junit.Assume.assumeTrue("LAB-ONLY: pass -e qaLabOnly true on a disposable test device",InstrumentationRegistry.getArguments().getString("qaLabOnly")=="true")
        val existing=repo.snapshot().userAccounts().filter { !it.id.startsWith("qa-") }
        assertTrue("Refusing to seed: this database holds non-fixture accounts (possible real user data)",existing.isEmpty())
        repo.seed();repo.createAccount("QA Euro account",Currency.EUR,AccountType.ASSET,123456,PaymentMethod.DEBIT,"0001","qa-upgrade-account")
        repo.postPayment("qa-upgrade-account","food",12345,EntryKind.EXPENSE,"Synthetic upgrade fixture",Instant.now(),"qa-upgrade-expense")
        repo.saveCategory(Category("qa-books","Books","كتب","📚","#8DB7F2",listOf("books","كتاب")))
        repo.setting("qaUpgradeMarker","retained");repo.setting("privacyScreen","false");repo.setting("language","en");repo.setting("theme","dark")
        DeviceSecrets(context).rememberRecoverySecret("synthetic upgrade recovery phrase".toCharArray())
        val keyFile=File(context.noBackupFilesDir,"database-key.v1")
        File(context.noBackupFilesDir,"qa-key-hash").writeBytes(MessageDigest.getInstance("SHA-256").digest(keyFile.readBytes()))
        assertEquals(111111L,repo.snapshot().balance("qa-upgrade-account"))
    }
    @Test fun verifyUpgradeMarker()=runBlocking {
        val s=repo.snapshot();assertEquals("retained",s.setting("qaUpgradeMarker","missing"));assertEquals(111111L,s.balance("qa-upgrade-account"));assertEquals("EUR",s.accounts.first { it.id=="qa-upgrade-account" }.currency)
        assertEquals(1,s.entries.count { it.idempotencyKey=="qa-upgrade-expense" });assertTrue(s.categoryRows().any { it.id=="qa-books"&&it.arabic=="كتب" })
        // Each seeded setting is checked on its own; "missing" default means an absent value fails.
        assertEquals("false",s.setting("privacyScreen","missing"));assertEquals("en",s.setting("language","missing"));assertEquals("dark",s.setting("theme","missing"))
        val expense=s.entries.single { it.idempotencyKey=="qa-upgrade-expense" }
        assertEquals(12345L,expense.postings.single { it.accountId=="qa-upgrade-account" }.signedMinor.let { Math.abs(it) })
        assertEquals("Synthetic upgrade fixture",expense.note)
        assertEquals("synthetic upgrade recovery phrase",String(DeviceSecrets(context).recoverySecret()!!))
        assertArrayEquals(File(context.noBackupFilesDir,"qa-key-hash").readBytes(),MessageDigest.getInstance("SHA-256").digest(File(context.noBackupFilesDir,"database-key.v1").readBytes()))
    }
    @Test fun nativeWhisperTranscribesEnglishFixtureOnAndroid() {
        val files=context.filesDir;val model=File(files,"ggml-base.bin");val wav=File(files,"jfk.wav")
        assertTrue("Push the public test fixtures before running",model.exists()&&wav.exists())
        val bytes=wav.readBytes();val buffer=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);assertEquals("RIFF",String(bytes,0,4));var offset=12;var dataStart=-1;var dataSize=0
        while(offset+8<=bytes.size){val name=String(bytes,offset,4);val size=buffer.getInt(offset+4);require(size>=0&&offset+8L+size<=bytes.size);if(name=="data"){dataStart=offset+8;dataSize=size;break};offset+=8+size+(size%2)}
        assertTrue(dataStart>=0);buffer.position(dataStart);val samples=FloatArray(dataSize/2){buffer.short/32768f}
        val handle=WhisperNative.open(model.absolutePath);assertTrue(handle!=0L)
        try { val text=String(requireNotNull(WhisperNative.transcribe(handle,samples,2))).lowercase();assertTrue(text,text.contains("fellow")&&text.contains("country")) }finally{WhisperNative.close(handle);samples.fill(0f);bytes.fill(0)}
    }
    @Test fun nativeSpeechCancelAndConcurrentCloseAreSafeAndIdempotent() {
        val model=File(context.filesDir,"ggml-base.bin");assertTrue("Stage verified public base model first",model.exists())
        val handle=WhisperNative.open(model.absolutePath);assertTrue(handle!=0L)
        WhisperNative.cancel(handle);assertNull(WhisperNative.transcribe(handle,FloatArray(512),2))
        val failures=java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val workers=List(8){Thread { try { repeat(20){WhisperNative.cancel(handle);WhisperNative.close(handle)} }catch(e:Throwable){failures.add(e)} }}
        workers.forEach { it.start() };workers.forEach { it.join() };assertTrue(failures.toString(),failures.isEmpty())
        assertNull(WhisperNative.transcribe(handle,FloatArray(512),2));WhisperNative.close(handle);WhisperNative.cancel(0);WhisperNative.close(0)
    }

}
