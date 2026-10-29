package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.Description
import java.io.File

/** External native UI setup; the existing private durable preimage owns exact recovery. */
class BackupDesignPhase {
    private val args get()=InstrumentationRegistry.getArguments()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun label()=requireNotNull(args.getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,24}").matches(it)) }
    private fun expected()=requireNotNull(args.getString("expectedWallet")).also { require(Regex("[a-f0-9]{64}").matches(it)) }
    @Test fun prepareAppearanceForExternalJourney():Unit=runBlocking {
        val language=requireNotNull(args.getString("language")).also { require(it in listOf("en","ar")) }
        val theme=requireNotNull(args.getString("theme")).also { require(it in listOf("dark","light")) }
        val audio=requireNotNull(args.getString("audio")).also { require(it in listOf("true","false")) }
        withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        assertEquals(expected(),repo.fingerprint())
        val state=repo.snapshot()
        assertEquals(setOf("survey-egp","survey-eur","qa06-bank-f20-csv42"),state.userAccounts().map { it.id }.toSet())
        assertEquals(10,state.entries.size)
        assertEquals(96500L,state.balance("survey-egp"));assertEquals(10000L,state.balance("survey-eur"));assertEquals(116000L,state.balance("qa06-bank-f20-csv42"))
        val folder=File(context.filesDir,"qa-f21/${label()}");check(!folder.exists());check(folder.mkdirs())
        BackupFixturePreimage.capture(Description.createTestDescription(javaClass,label()))
        try {
            repo.setting("language",language);repo.setting("theme",theme);repo.setting("backupAudio",audio)
            repo.setting("appLock","false");repo.setting("privacyScreen","false")
            File(folder,"appearance.json").writeText(JSONObject().put("before",expected()).put("language",language).put("theme",theme).put("audio",audio).put("fontScale",context.resources.configuration.fontScale).put("durablePreimageRetainedPrivately",true).toString(2))
        }catch(failure:Throwable) {
            runCatching { BackupFixturePreimage.recoverPending() }.exceptionOrNull()?.let(failure::addSuppressed);throw failure
        }
    }
    @Test fun restoreAfterExternalJourney():Unit=runBlocking {
        BackupFixturePreimage.recoverPending()
        val after=repo.fingerprint();assertEquals(expected(),after)
        File(context.filesDir,"qa-f21/${label()}/wallet-guard.json").writeText(JSONObject().put("before",expected()).put("after",after).put("walletUnchanged",true).toString(2))
    }
}
