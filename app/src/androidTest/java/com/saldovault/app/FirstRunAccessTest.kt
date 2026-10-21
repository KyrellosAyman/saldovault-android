package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class FirstRunAccessTest {
    @get:Rule val ui=createEmptyComposeRule()
    private lateinit var scenario:ActivityScenario<MainActivity>
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun prepare() {
        context.getSharedPreferences(AccessPlan.preferences,0).edit().clear().commit()
        runBlocking { val repo=(context.applicationContext as VaultApp).repository;repo.seed();repo.setting("appLock","false");repo.setting("language","en") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("setup-skip").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close(){if(::scenario.isInitialized)scenario.close();context.getSharedPreferences(AccessPlan.preferences,0).edit().putInt("completed",AccessPlan.version).commit()}
    @Test fun firstRunActionsRemainReachableAfterRecreation() {
        scenario.recreate()
        ui.waitUntil(120000){ui.onAllNodesWithTag("setup-allow").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("setup-allow").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("setup-skip").performScrollTo().assertIsDisplayed().performClick()
        ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun firstRunOffersAllThreeAccessReasonsAndSkipPersistsOnRelaunch() {
        listOf("Bank SMS","Microphone","Notifications").forEach {ui.onNodeWithText(it).assertIsDisplayed()}
        ui.onNodeWithTag("setup-skip").performClick()
        ui.onNodeWithTag("setup-skip").assertDoesNotExist()
        scenario.recreate()
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("setup-skip").assertDoesNotExist()
        assertEquals(AccessPlan.version,context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0))
    }
}
