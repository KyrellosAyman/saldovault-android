package com.saldovault.app

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.integration.PendingDriveBackup
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class VaultExecutionTest {
    @Test fun inlineFailureDoesNotPublishGlobalFeedback() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as VaultApp
        val store=ViewModelStore();lateinit var model:VaultModel
        instrumentation.runOnMainSync { model=ViewModelProvider(store,ViewModelProvider.AndroidViewModelFactory.getInstance(app))[VaultModel::class.java] }
        try { runBlocking { withTimeout(15000) {
            var inline:String?=null
            model.execute(reportFailure={false},onFailure={
                assertEquals(Looper.getMainLooper(),Looper.myLooper());inline=it.message
            }) { throw IllegalArgumentException("Synthetic inline failure") }.join()
            assertEquals("Synthetic inline failure",inline)
            assertNull(model.message.value);assertFalse(model.busy.value)

            var cleanup=false
            model.execute(onFailure={cleanup=true}) { throw IllegalArgumentException("Synthetic default failure") }.join()
            assertTrue(cleanup);assertNotNull(model.message.value);assertFalse(model.busy.value)
            instrumentation.runOnMainSync { model.clearMessage() }

            var visible=true;val waiting=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
            val pending=model.execute(reportFailure={!visible},onFailure={inline=it.message}) {
                waiting.complete(Unit);release.await();throw IllegalArgumentException("Synthetic dismissed failure")
            }
            waiting.await();instrumentation.runOnMainSync { visible=false };release.complete(Unit);pending.join()
            assertNotNull(model.message.value);assertFalse(model.busy.value)
            instrumentation.runOnMainSync { model.clearMessage() }

            var failed=false;val entered=CompletableDeferred<Unit>()
            model.execute(reportFailure={false},onFailure={failed=true}) { entered.complete(Unit);awaitCancellation() }
                .also { entered.await();it.cancelAndJoin() }
            assertFalse(failed);assertNull(model.message.value);assertFalse(model.busy.value)
        } } }finally { instrumentation.runOnMainSync { store.clear() } }
    }
    @Test fun workUsesIoButUiStateAndCallbacksPublishOnMain() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as VaultApp
        val store=ViewModelStore();lateinit var model:VaultModel
        instrumentation.runOnMainSync { model=ViewModelProvider(store,ViewModelProvider.AndroidViewModelFactory.getInstance(app))[VaultModel::class.java] }
        val events=CopyOnWriteArrayList<Pair<String,Boolean>>()
        fun record(name:String) { events+=name to (Looper.myLooper()==Looper.getMainLooper()) }
        try { runBlocking { withTimeout(15000) {
            // Unconfined collectors observe the emitting thread without a dispatcher masking it.
            val busy=launch(Dispatchers.Unconfined){model.busy.drop(1).take(6).collect { record("busy:$it") }}
            val messages=launch(Dispatchers.Unconfined){model.message.filterNotNull().take(2).collect { record("message") }}
            val pending=launch(Dispatchers.Unconfined){model.pendingBackup.filterNotNull().take(1).collect { record("pending") }}
            val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
            model.execute(onSuccess={record("success")}) {
                assertNotEquals(Looper.getMainLooper(),Looper.myLooper());entered.complete(Unit);release.await()
                model.report("Synthetic execution feedback")
                model.reviewBackup(PendingDriveBackup(null,null,true,"synthetic","revision"))
            }.also { entered.await();release.complete(Unit);it.join() }
            model.execute(onFailure={record("failure")}) { throw IllegalArgumentException("Synthetic failure") }.join()
            val started=CompletableDeferred<Unit>()
            model.execute { started.complete(Unit);awaitCancellation() }.also { started.await();it.cancelAndJoin() }
            busy.join();messages.join();pending.join()
            assertEquals(2,events.count { it.first=="message" })
            assertTrue("UI state or callback published off main: $events",events.all { it.second })
            assertFalse(model.busy.value)
        } } }finally { instrumentation.runOnMainSync { store.clear() } }
    }
}
