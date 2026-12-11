package com.saldovault.app

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.Description
import java.io.File

/** Explicit durable preparation; the host runs recovery after Maestro has exited. */
class LocalizationGuiPhase {
    @Test fun capturePreimageForBilingualGui():Unit=runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation();val context=instrumentation.targetContext
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val app=context.applicationContext as VaultApp
        withTimeout(20000){app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val repo=app.repository;val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card")&&state.entries.size==8)
        check(state.setting("language","en")=="en"&&state.setting("theme","dark")=="dark"&&state.setting("appLock","false")=="false"&&state.setting("privacyScreen","true")=="false")
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        val folder=File(context.filesDir,"qa-f02/$label");check(!folder.exists());check(folder.mkdirs())
        val original=repo.fingerprint()
        BackupFixturePreimage.capture(Description.createTestDescription(LocalizationGuiPhase::class.java,"F02 bilingual GUI $label"))
        check(original==repo.fingerprint())
        File(folder,"gui-prepared.json").writeText(JSONObject().put("fingerprintBefore",original).put("durablePrivatePreimageCaptured",true).put("hostRecoveryRequired",true).toString(2))
    }
}
