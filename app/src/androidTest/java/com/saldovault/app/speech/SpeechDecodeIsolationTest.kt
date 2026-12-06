package com.saldovault.app.speech

import android.app.ActivityManager
import android.os.Process
import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import kotlin.math.PI

@RunWith(AndroidJUnit4::class)
class SpeechDecodeIsolationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun nativeDecoderIsPrivateAndInDifferentProcess() {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getServiceInfo(ComponentName(context, SpeechDecodeService::class.java), 0)
        assertFalse(info.exported)
        assertEquals(context.packageName + ":speechdecode", info.processName)
        @Suppress("DEPRECATION")
        val recorder = context.packageManager.getServiceInfo(ComponentName(context, DiaryService::class.java), 0)
        assertNotEquals(recorder.processName, info.processName)
    }

    @Test fun rejectsInvalidAudioAndCanCancelAndReconnect() = runBlocking {
        SpeechDecodeClient(context).use { client ->
            assertNull(client.decode(byteArrayOf(1), VoiceLanguage.AUTOMATIC, compact = true, preview = true))
            assertNull(client.decode(ByteArray(288002), VoiceLanguage.AUTOMATIC, compact = true, preview = true))
            val request = async(start = CoroutineStart.UNDISPATCHED) {
                client.decode(ByteArray(1024), VoiceLanguage.AUTOMATIC, compact = true, preview = true)
            }
            client.close()
            assertNull(withTimeout(5_000) { request.await() })
        }
        delay(750)
        SpeechDecodeClient(context).use { next ->
            // Constant PCM must yield an empty (successful) transcript, not an error.
            val result = next.decode(ByteArray(1024), VoiceLanguage.AUTOMATIC, compact = true, preview = false)
            assertNotNull("Fresh worker should remain usable", result)
            assertEquals(0, result!!.size)
        }
    }
    @Test fun workerDeathKeepsWalletAliveAndFreshWorkerRecovers() = runBlocking {
        val mainPid = Process.myPid()
        val processName = context.packageName + ":speechdecode"
        val activityManager = context.getSystemService(ActivityManager::class.java)
        SpeechDecodeClient(context).use { client ->
            assertNotNull(client.decode(ByteArray(1024), VoiceLanguage.AUTOMATIC, compact = true, preview = true))
            val worker = activityManager.runningAppProcesses.orEmpty().firstOrNull { it.processName == processName }
            assertNotNull("Bound decoder process must be running", worker)
            val pid = requireNotNull(worker).pid
            assertNotEquals(mainPid, pid)
            // Test-only, same-app process termination simulates a native worker crash.
            Process.killProcess(pid)
            withTimeout(10_000) {
                while (activityManager.runningAppProcesses.orEmpty().any { it.pid == pid }) delay(100)
            }
            delay(750)
            assertEquals(mainPid, Process.myPid())
            assertNull(client.decode(ByteArray(1024), VoiceLanguage.AUTOMATIC, compact = true, preview = true))
        }
        delay(750)
        SpeechDecodeClient(context).use { next ->
            val result = next.decode(ByteArray(1024), VoiceLanguage.AUTOMATIC, compact = true, preview = false)
            assertNotNull("A fresh decoder must reconnect after worker death", result)
            assertEquals(0, result!!.size)
        }
    }
    @Test fun nonConstantAudioExercisesTheActualNativeWorker() = runBlocking {
        // Synthetic tone is a native-path smoke test, not a speech-accuracy fixture.
        val pcm = ByteBuffer.allocate(32_000).order(ByteOrder.LITTLE_ENDIAN)
        repeat(16_000) { i -> pcm.putShort((sin(2 * PI * 440 * i / 16_000) * 800).toInt().toShort()) }
        SpeechDecodeClient(context).use { client ->
            val result = client.decode(pcm.array(), VoiceLanguage.AUTOMATIC, compact = true, preview = false)
            assertNotNull("Bundled native model must complete a nonconstant audio window", result)
        }
    }
}
