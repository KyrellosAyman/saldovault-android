package com.saldovault.app

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.junit4.ComposeTestRule

/** Require matching native frames; a transient null read is never accepted as an image. */
internal fun ComposeTestRule.stableNativeScreenshot(automation:UiAutomation):Bitmap {
    var previous:Bitmap?=null
    var prior:Bitmap?=null
    val timings=StringBuilder()
    val realStart=SystemClock.elapsedRealtime();val clockStart=mainClock.currentTime
    try {
        waitUntil(10000) {
            if(mainClock.autoAdvance) {
                val lag=SystemClock.elapsedRealtime()-realStart-(mainClock.currentTime-clockStart)
                if(lag>0)mainClock.advanceTimeBy(lag)
            }
            SystemClock.sleep(150)
            val start=SystemClock.elapsedRealtime();val clock=mainClock.currentTime
            val current=automation.takeScreenshot()?:return@waitUntil false
            val settled=previous?.sameAs(current)==true
            timings.append("clock=$clock,captureMs=${SystemClock.elapsedRealtime()-start},same=$settled\n")
            prior?.recycle();prior=previous;previous=current
            settled
        }
        return requireNotNull(previous).also { previous=null }
    }catch(failure:androidx.compose.ui.test.ComposeTimeoutException) {
        runCatching {
            check(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
            val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
            val folder=java.io.File(context.filesDir,"qa-native-screenshot-failures/${SystemClock.elapsedRealtime()}")
            check(folder.mkdirs())
            java.io.File(folder,"timings.txt").writeText(timings.toString())
            for((name,bitmap)in listOf("before" to prior,"after" to previous))bitmap?.let { frame->
                java.io.File(folder,"$name.png").outputStream().use { check(frame.compress(Bitmap.CompressFormat.PNG,100,it)) }
            }
        }.exceptionOrNull()?.let(failure::addSuppressed)
        throw failure
    }finally { previous?.recycle();prior?.recycle() }
}
