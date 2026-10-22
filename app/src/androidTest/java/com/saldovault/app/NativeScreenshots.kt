package com.saldovault.app

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.junit4.ComposeTestRule

/** Require matching native frames; a transient null read is never accepted as an image. */
internal fun ComposeTestRule.stableNativeScreenshot(automation:UiAutomation):Bitmap {
    var previous:Bitmap?=null
    try {
        waitUntil(10000) {
            SystemClock.sleep(150)
            val current=automation.takeScreenshot()?:return@waitUntil false
            val settled=previous?.sameAs(current)==true
            previous?.recycle();previous=current
            settled
        }
        return requireNotNull(previous).also { previous=null }
    }finally { previous?.recycle() }
}
