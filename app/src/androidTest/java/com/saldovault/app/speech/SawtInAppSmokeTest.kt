package com.saldovault.app.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SawtInAppSmokeTest {
    @Test
    fun freshInstallDownloadsAndActivatesTheOfflineModel() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("runSawtInApp") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(SawtPack.supported)
        assertNull(SawtPack.installed(context))
        assertEquals(SawtPhase.IDLE, SawtPack.status(context).phase)

        assertEquals(SawtPhase.WAITING, SawtPack.start(context).phase)
        assertEquals(SawtPhase.IDLE, SawtPack.cancelDownload(context).phase)
        assertEquals(SawtPhase.WAITING, SawtPack.start(context).phase)
        withTimeout(25 * 60 * 1000L) {
            var status = SawtPack.status(context)
            while (status.busy) {
                android.util.Log.i("SawtInAppTest", "${status.phase} ${status.percent}%")
                delay(4_000)
                status = SawtPack.status(context)
            }
            assertEquals(SawtPhase.READY, status.phase)
        }
        assertEquals(SawtPack.modelBytes, requireNotNull(SawtPack.installed(context)).length())
        assertEquals(SawtPhase.READY, SawtPack.status(context).phase)
        assertEquals(SawtPhase.READY, SawtPack.start(context).phase)
        val checkpoint = requireNotNull(SawtPack.source(context))
        withTimeout(15_000L) {
            while (checkpoint.exists()) delay(250L)
        }
    }
}
