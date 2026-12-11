package com.saldovault.app

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class InitialLoadTest {
    @Test fun doesNotExposeAnEmptyWalletBeforeItsFirstDatabaseSnapshot()=runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as VaultApp
        app.repository.seed()
        app.repository.createAccount("Initial load fixture",Currency.EGP,AccountType.ASSET,97500,PaymentMethod.DEBIT,null,"initial-load-fixture")
        val store=ViewModelStore()
        lateinit var model:VaultModel
        try {
            instrumentation.runOnMainSync {
                model=ViewModelProvider(store,ViewModelProvider.AndroidViewModelFactory.getInstance(app))[VaultModel::class.java]
            }
            assertNull("An unread wallet must not appear to be an empty wallet",model.state.value)
            val actual=withTimeout(30000){model.state.filterNotNull().first()}
            assertEquals(97500L,actual.balance("initial-load-fixture"))
        }finally { instrumentation.runOnMainSync { store.clear() } }
    }
}
