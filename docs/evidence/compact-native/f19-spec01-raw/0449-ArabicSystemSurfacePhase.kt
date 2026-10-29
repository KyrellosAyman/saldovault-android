package com.saldovault.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.res.Resources
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Actual Arabic OS surfaces on the existing synthetic wallet; no record/category is saved. */
class ArabicSystemSurfacePhase {
    @get:Rule(order=0) val preimage=BackupFixturePreimage()
    @get:Rule(order=1) val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val automation get()=instrumentation.uiAutomation
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val microphone=Manifest.permission.RECORD_AUDIO
    private val permissions=listOf(microphone,Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.POST_NOTIFICATIONS)
    private val settings=listOf("language","theme","appLock","privacyScreen")
    private val receipt=JSONObject().put("hostPermissionRestorationPending",true)
    private lateinit var folder:File

    private fun writeReceipt() { File(folder,"result.json").writeText(receipt.toString(2),Charsets.UTF_8) }
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { String(it.readBytes(),Charsets.UTF_8) }
    private fun permissionStates():Map<String,String> {
        val lines=shell("dumpsys package ${context.packageName}").lineSequence().map(String::trim).toList()
        return permissions.associateWith { permission->
            lines.single { it.startsWith("$permission: granted=") }.also { check(it.contains("flags=[")) }
        }
    }
    private fun find(node:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
        if(node==null)return null
        if(predicate(node))return node
        for(index in 0 until node.childCount)find(node.getChild(index),predicate)?.let { return it }
        return null
    }
    private fun root():AccessibilityNodeInfo? { if(Build.VERSION.SDK_INT>=34)automation.clearCache();return automation.rootInActiveWindow }
    private fun packageName()=root()?.packageName?.toString()
    private fun nativeTree(node:AccessibilityNodeInfo?):JSONObject {
        if(node==null)return JSONObject()
        val bounds=Rect().also(node::getBoundsInScreen)
        return JSONObject().put("package",node.packageName?.toString()).put("id",node.viewIdResourceName)
            .put("text",node.text?.toString()).put("description",node.contentDescription?.toString())
            .put("class",node.className?.toString()).put("bounds",bounds.toShortString())
            .put("clickable",node.isClickable).put("enabled",node.isEnabled).put("focused",node.isFocused)
            .put("children",JSONArray((0 until node.childCount).map { nativeTree(node.getChild(it)) }))
    }
    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(automation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }
        finally { image.recycle() }
        File(folder,"$name.json").writeText(JSONObject().put("systemLocales",Resources.getSystem().configuration.locales.toLanguageTags())
            .put("appLocales",context.resources.configuration.locales.toLanguageTags()).put("root",nativeTree(root())).toString(2),Charsets.UTF_8)
    }
    private fun permissionDialog(button:String,name:String) {
        ui.waitUntil(15000) { val node=root();node?.packageName?.toString()?.endsWith(".permissioncontroller")==true&&find(node){it.viewIdResourceName?.endsWith("/$button")==true}!=null }
        val node=requireNotNull(root())
        val message=requireNotNull(find(node){it.viewIdResourceName?.endsWith("/permission_message")==true}).text.toString()
        assertTrue("System permission message was not Arabic: $message",message.any { it in '\u0600'..'\u06ff' })
        capture(name)
        val action=requireNotNull(find(root()){it.viewIdResourceName?.endsWith("/$button")==true})
        assertTrue(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        ui.waitUntil(15000){packageName()==context.packageName}
    }
    private fun field(label:String)=ui.onNode(hasText(label) and hasSetTextAction() and hasAnyAncestor(isDialog()))
    private fun editable(label:String)=field(label).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test fun arabicMicrophoneRetryAndImagePickerCancellationPreserveDraftAndWallet():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        assertEquals("ar",Resources.getSystem().configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL,Resources.getSystem().configuration.layoutDirection)
        val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card")&&state.entries.size==8)
        check(context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0)==AccessPlan.version)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-f02/$label/arabic-system");check(!folder.exists());check(folder.mkdirs())
        val original=repo.fingerprint();val appearance=settings.associateWith { repo.dao.document("setting:$it") }
        val access=context.getSharedPreferences(AccessPlan.preferences,0)
        val accessBefore=access.all.mapValues { (_,value)->if(value is Set<*>)value.toSet()else value }
        val grantsBefore=permissionStates()
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(microphone))
        assertTrue(grantsBefore.getValue(microphone).contains("granted=false"))
        assertFalse(grantsBefore.getValue(microphone).contains("USER_SET"));assertFalse(grantsBefore.getValue(microphone).contains("USER_FIXED"))
        assertEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS))assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))
        receipt.put("permissionsBefore",JSONObject(grantsBefore)).put("accessPreferencesBefore",JSONArray(accessBefore.map { (key,value)->
            JSONObject().put("key",key).put("type",value?.javaClass?.simpleName).put("value",if(value is Set<*>)JSONArray(value.toList())else value)
        })).put("fingerprintBefore",original).put("systemLocales",Resources.getSystem().configuration.locales.toLanguageTags())
            .put("defaultLocales",LocaleList.getDefault().toLanguageTags()).put("appLocales",context.resources.configuration.locales.toLanguageTags())
            .put("package",context.packageName).put("api",Build.VERSION.SDK_INT).put("configuration",Resources.getSystem().configuration.toString())
        writeReceipt()
        val serviceFlags=automation.serviceInfo.flags
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        var scenario:ActivityScenario<MainActivity>?=null
        var primary:Throwable?=null
        try {
            repo.setting("language","ar");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
            val active=ActivityScenario.launch(MainActivity::class.java);scenario=active
            lateinit var model:VaultModel
            active.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            ui.waitUntil(30000){model.state.value?.setting("language","en")=="ar"&&ui.onAllNodesWithContentDescription("الإعدادات").fetchSemanticsNodes().isNotEmpty()}
            ui.stableNativeScreenshot(automation).recycle()
            ui.onNodeWithContentDescription("الإعدادات").performClick()
            val mic=hasText("الميكروفون") and hasClickAction()
            ui.onNode(mic).performScrollTo().assert(hasText("غير مسموح"))
            ui.stableNativeScreenshot(automation).recycle();ui.onNode(mic).performClick()
            permissionDialog("permission_deny_button","microphone-deny-ar-os")
            ui.onNodeWithText("لم يُسمح بالوصول. يمكنك تغييره من إعدادات التطبيق في أندرويد.").assertIsDisplayed()
            capture("microphone-app-denied")
            ui.onNodeWithText("حسناً").performClick()
            assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(microphone))
            ui.onNode(mic).performScrollTo().assert(hasText("غير مسموح"));ui.stableNativeScreenshot(automation).recycle();ui.onNode(mic).performClick()
            permissionDialog("permission_allow_foreground_only_button","microphone-retry-ar-os")
            ui.waitUntil(10000){context.checkSelfPermission(microphone)==PackageManager.PERMISSION_GRANTED}
            ui.onNode(mic).performScrollTo().assert(hasText("مسموح"));capture("microphone-app-allowed")
            receipt.put("nativeDenyRetryAllowPassed",true).put("permissionsAfterGrant",JSONObject(permissionStates()));writeReceipt()

            ui.onNodeWithTag("nav-more").performClick()
            ui.onNode(hasText("الفئات والأيقونات") and hasClickAction()).performScrollTo();ui.stableNativeScreenshot(automation).recycle()
            ui.onNode(hasText("الفئات والأيقونات") and hasClickAction()).performClick()
            ui.onNodeWithText("فئة جديدة").performScrollTo();ui.stableNativeScreenshot(automation).recycle();ui.onNodeWithText("فئة جديدة").performClick()
            assertEquals("",editable("الاسم بالإنجليزية"));assertEquals("",editable("الاسم بالعربية"))
            val english="QA Arabic picker $label";val arabic="مسودة اختيار $label"
            field("الاسم بالإنجليزية").performTextReplacement(english);field("الاسم بالعربية").performTextReplacement(arabic)
            field("الاسم بالعربية").performImeAction()
            assertEquals(english,editable("الاسم بالإنجليزية"));assertEquals(arabic,editable("الاسم بالعربية"))
            capture("draft-before-picker")
            receipt.put("draftBefore",JSONObject().put("english",english).put("arabic",arabic));writeReceipt()
            val draftFingerprint=repo.fingerprint()
            ui.onNodeWithText("استخدام صورة شخصية").performScrollTo();ui.stableNativeScreenshot(automation).recycle();ui.onNodeWithText("استخدام صورة شخصية").performClick()
            ui.waitUntil(15000){packageName()=="com.google.android.documentsui"}
            assertTrue("DocumentsUI did not expose Arabic text",find(root()){it.text?.any { char->char in '\u0600'..'\u06ff' }==true}!=null)
            capture("image-picker-ar-os")
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            ui.waitUntil(15000){packageName()==context.packageName}
            ui.onNodeWithText("تصميم الفئة").assertIsDisplayed()
            field("الاسم بالإنجليزية").performScrollTo();assertEquals(english,editable("الاسم بالإنجليزية"))
            field("الاسم بالعربية").performScrollTo();assertEquals(arabic,editable("الاسم بالعربية"))
            assertEquals("Picker cancellation changed the wallet",draftFingerprint,repo.fingerprint())
            capture("draft-after-picker")
            receipt.put("draftAfter",JSONObject().put("english",editable("الاسم بالإنجليزية")).put("arabic",editable("الاسم بالعربية")))
                .put("actualArabicDocumentsUiCancelled",true).put("draftEditableTextPreserved",true);writeReceipt()
            ui.onNode(hasText("إلغاء") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            ui.onAllNodes(isDialog()).assertCountEquals(0)
        }catch(failure:Throwable) { primary=failure;receipt.put("failure",failure.toString());writeReceipt();throw failure }
        finally {
            val cleanup=runCatching {
                // Commit exact app/preference restoration before framework teardown can block.
                repo.db.withTransaction { appearance.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
                val editor=access.edit().clear()
                accessBefore.forEach { (key,value)->when(value) {
                    is String->editor.putString(key,value)
                    is Boolean->editor.putBoolean(key,value)
                    is Int->editor.putInt(key,value)
                    is Long->editor.putLong(key,value)
                    is Float->editor.putFloat(key,value)
                    is Set<*>->editor.putStringSet(key,value.map { it as String }.toSet())
                    else->error("Unsupported access preference type: $key")
                } }
                check(editor.commit());assertEquals(accessBefore,access.all)
                assertEquals("System surfaces changed original wallet rows",original,repo.fingerprint())
                val after=permissionStates()
                assertEquals(grantsBefore.filterKeys { it!=microphone },after.filterKeys { it!=microphone })
                // Revoking our granted permission kills instrumentation; the host restores it after terminal OK.
                receipt.put("permissionsBeforeHostRestore",JSONObject(after)).put("hostPermissionRestorationPending",true)
                    .put("fingerprintAfter",repo.fingerprint()).put("exactWalletRestored",true).put("accessPreferencesRestored",true)
                writeReceipt()
            }.exceptionOrNull()
            try { scenario?.close() }catch(failure:Throwable) { if(cleanup!=null)cleanup.addSuppressed(failure)else if(primary!=null)primary.addSuppressed(failure)else throw failure }
            finally { automation.serviceInfo=automation.serviceInfo.apply { flags=serviceFlags } }
            if(cleanup!=null){if(primary!=null)primary.addSuppressed(cleanup)else throw cleanup}
        }
    }
}
