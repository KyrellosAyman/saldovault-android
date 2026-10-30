package com.saldovault.app

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.Description
import java.io.File

/** Explicit external-UI appearance preparation; the existing durable journal owns restoration. */
class ReportsDesignPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun label()=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,24}").matches(it)) }
    @Test fun prepareAppearanceForExternalJourney():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val args=InstrumentationRegistry.getArguments()
        val language=requireNotNull(args.getString("language"));require(language in listOf("en","ar"))
        val theme=requireNotNull(args.getString("theme"));require(theme in listOf("dark","light"))
        val folder=File(context.filesDir,"qa-f20/${label()}");check(!folder.exists());check(folder.mkdirs())
        withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        val state=repo.snapshot()
        assertEquals(setOf("survey-egp","survey-eur"),state.userAccounts().map { it.id }.toSet())
        assertEquals(setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"),state.entries.map { it.idempotencyKey }.toSet())
        assertEquals(96500L,state.balance("survey-egp"));assertEquals(10000L,state.balance("survey-eur"))
        val before=repo.fingerprint()
        BackupFixturePreimage.capture(Description.createTestDescription(javaClass,"external-$language-$theme"))
        try {
            repo.setting("language",language);repo.setting("theme",theme)
            repo.setting("appLock","false");repo.setting("privacyScreen","false")
            File(folder,"appearance.json").writeText(JSONObject().put("before",before).put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("durablePreimageRetainedPrivately",true).toString(2))
        }catch(failure:Throwable) {
            runCatching { BackupFixturePreimage.recoverPending() }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }
    @Test fun restoreAfterExternalJourney() {
        BackupFixturePreimage.recoverPending()
    }
}
