package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.time.*
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Explicit actual-reader phase. The host delivers every shortcut through the verified evdev device. */
@RunWith(AndroidJUnit4::class)
class RecurringTalkBackPhase {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val runId=requireNotNull(InstrumentationRegistry.getArguments().getString("qaRunId"))
    private lateinit var automation:UiAutomation
    private var sequence=0
    private val results=JSONArray()
    private val trace=JSONArray()
    private val images=linkedMapOf<String,ByteArray>()
    private val rule="reader-recurring-rule"
    private val bank="reader-recurring-bank"
    private val loan="reader-recurring-loan"
    private val settings=setOf("setting:language","setting:theme","setting:appLock","setting:privacyScreen","setting:homeTimezone")
    private val checkpoint get()=File(context.filesDir,"qa-ux-f16-recurring-reader-preimage.json")
    private fun guardDevice() {
        check(Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        require(Regex("[a-zA-Z0-9-]{1,64}").matches(runId))
        val avd=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("getprop ro.boot.qemu.avd_name"))
            .bufferedReader().use { it.readText().trim() }
        check(avd=="SaldoVault_Recurring_API36") { "Reader recovery requires the dedicated recurring AVD" }
    }
    private fun waitFor(message:String,timeout:Long=20000,condition:()->Boolean) {
        val end=SystemClock.uptimeMillis()+timeout
        while(SystemClock.uptimeMillis()<end) { if(condition())return;SystemClock.sleep(100) }
        error(message)
    }
    private fun find(node:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
        if(node==null||!node.refresh())return null
        if(predicate(node))return node
        for(index in 0 until node.childCount)find(node.getChild(index),predicate)?.let { return it }
        return null
    }
    private fun named(node:AccessibilityNodeInfo?,label:String)=find(node) {
        it.text?.toString()==label||it.contentDescription?.toString()==label||it.hintText?.toString()==label
    }!=null
    private fun contains(node:AccessibilityNodeInfo?,label:String)=find(node) {
        listOf(it.text,it.contentDescription,it.hintText).any { value->value?.contains(label)==true }
    }!=null
    private fun focus()=automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        ?.takeIf { it.refresh()&&it.isAccessibilityFocused&&it.packageName?.toString()==context.packageName }
    private fun observation(node:AccessibilityNodeInfo,expected:List<String> = emptyList()):JSONObject {
        val subtree=JSONArray();val content=mutableListOf<String>();var characters=0
        fun capture(current:AccessibilityNodeInfo,parent:Int,depth:Int) {
            check(current.refresh()&&current.windowId==node.windowId)
            check(depth<=16&&subtree.length()<128) { "Focused subtree exceeds the complete recording bound" }
            val bounds=android.graphics.Rect().also(current::getBoundsInScreen)
            val row=JSONObject().put("parent",parent).put("depth",depth).put("window",current.windowId)
                .put("package",current.packageName?.toString()?:JSONObject.NULL).put("visible",current.isVisibleToUser).put("accessibilityFocused",current.isAccessibilityFocused)
                .put("class",current.className).put("role",androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(current).roleDescription)
                .put("bounds",bounds.flattenToString()).put("enabled",current.isEnabled).put("clickable",current.isClickable)
                .put("editable",current.isEditable).put("checkable",current.isCheckable).put("checked",current.isChecked).put("selected",current.isSelected)
            for((key,value)in listOf("text" to current.text,"description" to current.contentDescription,"hint" to current.hintText,"state" to current.stateDescription,"error" to current.error)) {
                val full=value?.toString();row.put(key,full?:JSONObject.NULL)
                if(full!=null) { characters+=full.length;check(characters<=65536) { "Focused subtree text exceeds the complete recording bound" };content+=full }
            }
            val index=subtree.length();subtree.put(row)
            for(child in 0 until current.childCount)capture(requireNotNull(current.getChild(child)),index,depth+1)
        }
        capture(node,-1,0)
        check(expected.all { it in content }) { "Focused subtree did not retain exact expected content: $expected" }
        return JSONObject(subtree.getJSONObject(0).toString()).put("native",node.toString()).put("focusedSubtree",subtree)
            .put("subtreeComplete",true).put("expectedContent",JSONArray(expected))
    }
    private fun switchObservation(label:String,checked:Boolean):JSONObject {
        val node=requireNotNull(focus())
        check(node.windowId==automation.rootInActiveWindow?.windowId&&node.isAccessibilityFocused&&node.isVisibleToUser&&
            node.packageName?.toString()==context.packageName&&node.isEnabled&&node.isClickable&&node.isCheckable&&!node.isEditable&&node.isChecked==checked&&named(node,label))
        val recorded=observation(node,listOf(label));val nodes=recorded.getJSONArray("focusedSubtree")
        val root=nodes.getJSONObject(0)
        check(node==focus()&&root.getBoolean("accessibilityFocused")&&root.getBoolean("checked")==checked)
        val proxy=if(root.getString("class")=="android.widget.Switch")0 else {
            check(root.getString("class")=="android.view.View")
            val matches=(1 until nodes.length()).filter { nodes.getJSONObject(it).optString("role")=="Switch" }
            check(matches.size==1) { "Switch requires exactly one native role proxy" }
            matches.single().also { index->
                val child=nodes.getJSONObject(index)
                check(child.getInt("parent")==0&&child.getInt("depth")==1&&child.getInt("window")==root.getInt("window")&&
                    child.getString("bounds")==root.getString("bounds")&&child.getString("package")==context.packageName&&
                    child.getString("class")=="android.view.View"&&child.getBoolean("visible")&&child.getBoolean("enabled")&&
                    !child.getBoolean("clickable")&&!child.getBoolean("checkable")&&!child.getBoolean("editable")&&!child.getBoolean("checked")&&
                    (1 until nodes.length()).none { nodes.getJSONObject(it).getInt("parent")==index }) { "Invalid native switch role proxy" }
            }
        }
        return recorded.put("switchProof",JSONObject().put("kind",if(proxy==0)"native-class" else "direct-role-proxy")
            .put("proxyIndex",proxy).put("label",label).put("checked",checked))
    }
    private fun alt(key:Int,control:Boolean=false) {
        check(++sequence<=1600) { "Finite reader shortcut budget exhausted" }
        val request=JSONObject().put("runId",runId).put("sequence",sequence).put("key",key).put("control",control)
        File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        waitFor("Host keyboard acknowledgement missing: $sequence",45000) {
            runCatching {
                val ack=JSONObject(File(context.filesDir,"qa03-key-ack.json").readText())
                ack.getString("runId")==runId&&ack.getInt("sequence")==sequence&&ack.getInt("key")==key&&ack.optBoolean("control",false)==control
            }.getOrDefault(false)
        }
    }
    private fun first() {
        alt(KeyEvent.KEYCODE_DPAD_LEFT,true)
        waitFor("Actual reader focus unavailable after first-item shortcut") { focus()!=null }
    }
    private fun walk(goal:String,startBackwards:Boolean=false,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo {
        val end=SystemClock.uptimeMillis()+180000
        val seen=mutableSetOf<String>()
        var backwards=startBackwards
        repeat(90) {
            val current=focus()
            if(current!=null&&predicate(current))return current.also { check(it.isVisibleToUser&&it.isEnabled) }
            check(SystemClock.uptimeMillis()<end) { "Reader traversal deadline: $goal" }
            if(!backwards&&automation.rootInActiveWindow?.window?.title?.toString() in listOf("More","المزيد")&&
                current?.isSelected==true&&(named(current,"More")||named(current,"المزيد")))backwards=true
            if(current!=null) {
                val identity=observation(current).let { listOf(it.optString("text"),it.optString("description"),it.optString("hint"),it.optString("bounds"),it.getInt("window")).joinToString("|") }
                check(seen.add(identity)) { "Reader traversal cycled before $goal" }
            }
            val event=automation.executeAndWaitForEvent({alt(if(backwards)KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&
                    it.source?.let { source->source!=current&&source==focus() }==true
            },5000)
            try {
                val next=requireNotNull(focus())
                check(event.source==next&&next!=current)
                trace.put(observation(next).put("goal",goal).put("sequence",sequence).put("eventText",event.text.toString()).put("movedFromPrevious",true))
            }finally { event.recycle() }
        }
        error("Reader navigation bound reached before $goal")
    }
    private fun action(label:String)=walk(label) { it.isClickable&&named(it,label) }
    private fun click(label:String) { action(label);alt(KeyEvent.KEYCODE_ENTER) }
    private fun returned(window:Int,label:String) {
        waitFor("Reader did not return to originating $label") {
            automation.rootInActiveWindow?.windowId==window&&focus()?.let { it.windowId==window&&it.isClickable&&named(it,label) }==true
        }
    }
    private fun image(name:String) {
        automation.waitForIdle(300,5000)
        val bitmap=requireNotNull(automation.takeScreenshot())
        try { images[name]=ByteArrayOutputStream().use { output->check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,output));output.toByteArray() } }
        finally { bitmap.recycle() }
    }
    private fun stopDueWork() {
        for(name in listOf("financial-due-check","financial-due-refresh"))
            WorkManager.getInstance(context).cancelUniqueWork(name).result.get(10,TimeUnit.SECONDS)
    }
    private fun durable(file:File,value:JSONObject) {
        val temp=File(file.parentFile,"${file.name}.$runId.pending")
        check(!temp.exists())
        FileOutputStream(temp).use { output->output.write(value.toString().toByteArray(Charsets.UTF_8));output.fd.sync() }
        Os.rename(temp.path,file.path)
        val directory=Os.open(requireNotNull(file.parentFile).path,OsConstants.O_RDONLY,0)
        try { Os.fsync(directory) }finally { Os.close(directory) }
    }
    private suspend fun restoreOwned(preimage:JSONObject):List<String> = withContext(NonCancellable) {
        guardDevice()
        check(preimage.getString("runId")==runId&&preimage.getString("ownedRule")==rule)
        check(preimage.getJSONArray("ownedAccounts").let { a->(0 until a.length()).map(a::getString).toSet() }==setOf(bank,loan))
        check(preimage.getJSONArray("ownedSettings").let { a->(0 until a.length()).map(a::getString).toSet() }==settings)
        val expectedOccurrence=preimage.getString("ownedOccurrence")
        val date=LocalDate.parse(expectedOccurrence.removePrefix("$rule:").removeSuffix(":09:15"))
        check(expectedOccurrence=="$rule:$date:09:15")
        val entryKeys=setOf("opening:$bank","opening:$loan","$expectedOccurrence:reader-partial:settlement","reader-bank-evidence")
        check(preimage.getJSONArray("ownedEntryKeys").let { a->(0 until a.length()).map(a::getString).toSet() }==entryKeys)
        check(preimage.getJSONArray("entries").length()==0&&Regex("[a-f0-9]{64}").matches(preimage.getString("fingerprint")))
        val original=VaultState(accounts=preimage.getJSONArray("accounts").objects().map { a->AccountRow(a.getString("id"),a.getString("name"),a.getString("currency"),a.getString("type"),a.getBoolean("archived")) },
            documents=preimage.getJSONArray("documents").objects().map { d->DocumentRow(d.getString("id"),d.getString("kind"),d.getString("payload"),d.getLong("updatedAt")) })
        check(original.userAccounts().isEmpty()&&original.docs("recurring").isEmpty()&&original.docs("occurrence").isEmpty())
        check(original.accounts.none { it.id in setOf(bank,loan) }&&original.documents.none { it.id in setOf(rule,"cursor:$rule",expectedOccurrence,"instrument:$bank","instrument:$loan") })
        stopDueWork()
        val notices=mutableListOf<String>()
        repo.db.withTransaction {
            val current=repo.snapshot();val oldAccountIds=original.accounts.map { it.id }.toSet()
            check(current.accounts.filter { it.id !in oldAccountIds }.all {
                it.currency=="EGP"&&(it.id==bank&&it.name=="Reader bank"&&it.type=="ASSET"||it.id==loan&&it.name=="Reader mortgage"&&it.type=="LIABILITY")
            }) { "Unknown account; retain reader preimage" }
            check(current.accounts.filter { it.id in oldAccountIds }.sortedBy { it.id }==original.accounts.sortedBy { it.id })
            current.docs("recurring").forEach { row->check(row.id==rule&&JSONObject(row.payload).let {
                it.getString("account")==bank&&it.getString("loanAccount")==loan&&it.getString("name")=="Reader mortgage"
            }) }
            check(current.docs("occurrence").all { it.id==expectedOccurrence&&JSONObject(it.payload).let { j->j.getString("rule")==rule&&j.getString("account")==bank&&j.getString("loanAccount")==loan } })
            val installments=current.entries.filter { it.idempotencyKey=="$expectedOccurrence:reader-partial:settlement"&&it.kind==EntryKind.INSTALLMENT }
            check(current.entries.all { entry->entry.idempotencyKey in entryKeys||entry.kind==EntryKind.REVERSAL&&
                entry.reversesId in installments.map { it.id }&&entry.idempotencyKey=="void-allocation:${entry.reversesId}" }) { "Unknown journal; retain reader preimage" }
            val oldDocs=original.documents.associateBy { it.id }
            val ownedDocs=current.documents.filter { row->row.id in setOf(rule,"cursor:$rule",expectedOccurrence,"instrument:$bank","instrument:$loan")||
                row.kind=="notice"&&JSONObject(row.payload).optString("occurrence")==expectedOccurrence }
            check(ownedDocs.all { row->when(row.id) {
                rule->row.kind=="recurring";"cursor:$rule"->row.kind=="cursor";expectedOccurrence->row.kind=="occurrence"
                "instrument:$bank","instrument:$loan"->row.kind=="instrument"&&JSONObject(row.payload).getString("account") in setOf(bank,loan)
                else->row.kind=="notice"&&row.id in setOf("notice:$expectedOccurrence:warning","notice:$expectedOccurrence:overdue")
            } })
            check(current.documents.filter { it.id !in settings&&it !in ownedDocs }.associateBy { it.id }==oldDocs.filterKeys { it !in settings }) { "Unknown or changed original document; retain reader preimage" }
            // Authenticate the complete scope above, then restore only owned raw rows before teardown reporting or closure.
            val sql=repo.db.openHelper.writableDatabase
            current.entries.forEach { entry->sql.execSQL("DELETE FROM postings WHERE entryId = ?",arrayOf(entry.id));sql.execSQL("DELETE FROM entries WHERE id = ?",arrayOf(entry.id)) }
            current.accounts.filter { it.id in setOf(bank,loan) }.forEach { sql.execSQL("DELETE FROM accounts WHERE id = ?",arrayOf(it.id)) }
            ownedDocs.forEach { row->repo.dao.deleteDocument(row.id);if(row.kind=="notice")notices+=row.id }
            settings.forEach { id->oldDocs[id]?.let { repo.dao.document(it) }?:repo.dao.deleteDocument(id) }
        }
        notices
    }
    @Test fun restoreRecurringReaderFixture():Unit=runBlocking {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        guardDevice()
        withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        val preimage=JSONObject(checkpoint.readText())
        val notices=restoreOwned(preimage)
        val after=repo.fingerprint();val before=preimage.getString("fingerprint")
        File(context.filesDir,"qa03-$runId-wallet.json").writeText(JSONObject().put("before",before).put("after",after).put("exactWalletRestored",before==after).put("recoveryOnly",true).toString())
        check(before==after) { "Scoped reader recovery differs from original wallet; retain preimage" }
        notices.forEach { context.getSystemService(NotificationManager::class.java).cancel(it,0) }
        check(checkpoint.delete())
        VaultJobs.install(context)
    }

    @Test fun recurringPaymentsScheduleAndHistoryUseActualTalkBackKeyboardInFourModes() {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        guardDevice()
        val originalFlags=automation.serviceInfo.flags
        waitFor("Enable installed TalkBack before this explicit phase") {
            context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
                .any { it.id.startsWith("com.google.android.marvin.talkback/") }
        }
        runBlocking { withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } } }
        stopDueWork()
        val original=runBlocking { repo.snapshot() };val before=runBlocking { repo.fingerprint() }
        check(original.entries.isEmpty()&&original.userAccounts().isEmpty()&&original.docs("recurring").isEmpty()&&original.docs("occurrence").isEmpty()) { "Requires the owned empty financial wallet" }
        check(!checkpoint.exists()) { "Recover the previous durable reader preimage before retrying" }
        val zone=ZoneId.of("Asia/Tokyo")
        val anchor=LocalDate.now(zone).minusDays(7).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val recurrence=Recurrence(rule,anchor,LocalTime.of(9,15),zone,unit=RepeatUnit.SELECTED_WEEKDAYS,maxCount=1,weekdays=setOf(DayOfWeek.MONDAY,DayOfWeek.WEDNESDAY))
        val expectedOccurrence=recurrence.between(anchor,anchor).single().key
        val entryKeys=setOf("opening:$bank","opening:$loan","$expectedOccurrence:reader-partial:settlement","reader-bank-evidence")
        check(original.accounts.none { it.id in setOf(bank,loan) }&&original.documents.none {
            it.id in setOf(rule,"cursor:$rule",expectedOccurrence,"instrument:$bank","instrument:$loan")
        }) { "Reader fixture identities must be unused" }
        val preimage=JSONObject().put("runId",runId).put("fingerprint",before)
            .put("ownedAccounts",JSONArray(listOf(bank,loan))).put("ownedRule",rule).put("ownedOccurrence",expectedOccurrence).put("ownedEntryKeys",JSONArray(entryKeys.toList()))
            .put("ownedSettings",JSONArray(settings.toList()))
            .put("accounts",JSONArray(original.accounts.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray()).put("documents",JSONArray(original.documents.map { d->JSONObject().put("id",d.id).put("kind",d.kind).put("payload",d.payload).put("updatedAt",d.updatedAt) }))
        durable(checkpoint,preimage)
        var scenario:ActivityScenario<MainActivity>?=null
        var primary:Throwable?=null
        var failedTree:JSONObject?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            val occurrence=runBlocking {
                repo.setting("appLock","false");repo.setting("privacyScreen","false");repo.setting("homeTimezone","Africa/Cairo")
                repo.createAccount("Reader bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821",bank)
                repo.createAccount("Reader mortgage",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,loan)
                PlanningService(repo).create("Reader mortgage",bank,"housing",10000,recurrence,auto=false,loanAccount=loan)
                val id=repo.snapshot().docs("occurrence").single().id
                PlanningService(repo).settle(id,"reader-partial",2500,200,100,Instant.now().minusSeconds(10))
                repo.postPayment(bank,"housing",7500,EntryKind.EXPENSE,"Reader bank evidence",Instant.now(),"reader-bank-evidence")
                id
            }
            val financial=runBlocking { repo.snapshot() }
            val occurrenceBefore=financial.docs("occurrence").single()
            val host=ActivityScenario.launch(MainActivity::class.java);scenario=host
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                val ar=language=="ar";fun tr(en:String,arabic:String)=if(ar)arabic else en
                val row=JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale)
                val observed=JSONArray();row.put("observations",observed);results.put(row)
                val routes=JSONArray();row.put("navigationRoutes",routes)
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                host.recreate()
                waitFor("Reader appearance did not settle") {
                    var ready=false
                    host.onActivity { val s=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme }
                    ready
                }
                val record=tr("Record actual payment","تسجيل السداد الفعلي")
                first()
                if(!named(automation.rootInActiveWindow,record)) {
                    if(automation.rootInActiveWindow?.window?.title?.toString() !in listOf("More","المزيد"))click(tr("More","المزيد"))
                    first();click(tr("Recurring expenses","المصروفات المتكررة"));first()
                }
                val partial=tr("Partially paid · overdue","سداد جزئي · متأخر")
                observed.put(observation(walk("partial overdue") { named(it,partial) },listOf(partial)))
                val remaining=tr("Remaining: ","المتبقي: ")+money(7500,Currency.EGP)
                first();observed.put(observation(walk("remaining amount") { contains(it,tr("Remaining: ","المتبقي: "))&&contains(it,"75 EGP") },listOf(remaining)))
                val sourceAccount=JSONObject(occurrenceBefore.payload).getString("localDate")+" · Reader bank"
                observed.put(observation(walk("source account") { contains(it,"Reader bank") },listOf(sourceAccount)))
                val parentWindow=requireNotNull(automation.rootInActiveWindow).windowId
                click(record)
                waitFor("Actual payment dialog not active") { automation.rootInActiveWindow?.let { it.windowId!=parentWindow&&named(it,tr("Actual payment","السداد الفعلي")) }==true }
                val paymentWindow=requireNotNull(automation.rootInActiveWindow).windowId
                first()
                for((label,value)in listOf(tr("Actual installment paid","المبلغ المسدد من القسط") to "75.00",tr("Actual interest","الفائدة الفعلية") to "0",tr("Actual fees","الرسوم الفعلية") to "0"))
                    observed.put(observation(walk(label) { it.isEditable&&contains(it,label) },listOf("$label · EGP",value)))
                val total=tr("Total cash paid: ","إجمالي النقد المسدد: ")+money(7500,Currency.EGP)
                observed.put(observation(walk("payment total") { contains(it,tr("Total cash paid: ","إجمالي النقد المسدد: "))&&contains(it,"75 EGP") },listOf(total)))
                val match=tr("Match a bank expense","مطابقة مصروف بنكي")
                observed.put(observation(action(match),listOf(match)));alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Bank match choices did not open") { automation.rootInActiveWindow?.let { it.windowId!=paymentWindow&&named(it,match) }==true }
                first();val bankChoice=walk("bank evidence radio option") { it.isCheckable&&contains(it,"Reader bank evidence") }
                val bankEvidence=financial.entries.single { it.idempotencyKey=="reader-bank-evidence" }.occurredAt.atZone(ZoneId.of("Africa/Cairo")).toLocalDate().toString()+" · Reader bank evidence"
                observed.put(observation(bankChoice,listOf(bankEvidence)));alt(KeyEvent.KEYCODE_ENTER);returned(paymentWindow,match)
                check(contains(focus(),"Reader bank evidence")||focus()?.stateDescription?.contains("Reader bank evidence")==true)
                first()
                val separate=tr("This was a separate payment","هذه معاملة أخرى مستقلة")
                walk(separate) { it.isCheckable&&named(it,separate) };observed.put(switchObservation(separate,false))
                alt(KeyEvent.KEYCODE_ENTER);waitFor("Separate payment switch did not enable") { focus()?.let { named(it,separate)&&it.isChecked }==true }
                observed.put(switchObservation(separate,true))
                alt(KeyEvent.KEYCODE_ENTER);waitFor("Separate payment switch did not disable") { focus()?.let { named(it,separate)&&!it.isChecked }==true }
                observed.put(switchObservation(separate,false))
                first();click(tr("Cancel","إلغاء"));returned(parentWindow,record)
                row.put("paymentFieldsRead",true).put("bankMatchRead",true).put("separatePaymentToggled",true).put("paymentCancelFocusReturned",true)

                first();click(tr("Edit schedule","تعديل الجدول"))
                waitFor("Schedule editor not active") { named(automation.rootInActiveWindow,tr("Edit recurring expense","تعديل المصروف المتكرر")) }
                val originalZone="09:15 · "+timeZoneLabel(ZoneId.of("Asia/Tokyo"),ar)
                first();observed.put(observation(walk("original schedule zone") { contains(it,timeZoneLabel(ZoneId.of("Asia/Tokyo"),ar)) },listOf(originalZone)))
                val advanced=tr("Advanced schedule","خيارات الجدول المتقدمة")
                val disclosure=action(advanced);check(disclosure.stateDescription?.toString()==tr("Collapsed","مطوي"))
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Advanced disclosure did not expose expanded reader state") { focus()?.let { named(it,advanced)&&it.stateDescription?.toString()==tr("Expanded","موسع") }==true }
                observed.put(observation(requireNotNull(focus()),listOf(advanced,tr("Expanded","موسع"))))
                val timeLabel=tr("Time · HH:mm · ","الوقت · ساعة:دقيقة · ")+timeZoneLabel(ZoneId.of("Asia/Tokyo"),ar)
                observed.put(observation(walk("original zone time field") { it.isEditable&&contains(it,timeLabel) },listOf(timeLabel,"09:15")))
                val collapseStart=requireNotNull(focus())
                check(collapseStart.windowId==automation.rootInActiveWindow?.windowId&&collapseStart.isVisibleToUser&&collapseStart.isEnabled&&collapseStart.isEditable&&contains(collapseStart,timeLabel))
                val collapseRoute=JSONObject().put("goal",advanced).put("direction","backward").put("startSequence",sequence)
                    .put("before",observation(collapseStart,listOf(timeLabel,"09:15"))).put("completed",false);routes.put(collapseRoute)
                val collapse=walk(advanced,startBackwards=true) { it.isClickable&&named(it,advanced) }
                check(collapse==focus()&&collapse.windowId==collapseStart.windowId&&collapse.stateDescription?.toString()==tr("Expanded","موسع"))
                collapseRoute.put("after",observation(collapse,listOf(advanced,tr("Expanded","موسع")))).put("endSequence",sequence).put("completed",true)
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Advanced disclosure did not collapse") { focus()?.let { named(it,advanced)&&it.stateDescription?.toString()==tr("Collapsed","مطوي") }==true }
                for(day in listOf(DayOfWeek.MONDAY,DayOfWeek.WEDNESDAY)) {
                    val dayLabel=day.getDisplayName(TextStyle.FULL,if(ar)Locale("ar")else Locale.ENGLISH)
                    walk(dayLabel) { it.isCheckable&&named(it,dayLabel) };observed.put(switchObservation(dayLabel,true))
                }
                first();click(tr("Cancel","إلغاء"));returned(parentWindow,tr("Edit schedule","تعديل الجدول"))
                row.put("originalZoneRead",true).put("advancedExpandedAndCollapsed",true).put("selectedWeekdayRolesRead",true).put("editCancelFocusReturned",true)

                val pause=tr("Prepare future occurrences","تجهيز الاستحقاقات القادمة")
                val pauseStart=requireNotNull(focus())
                check(pauseStart.windowId==parentWindow&&pauseStart.isVisibleToUser&&pauseStart.isEnabled&&pauseStart.isClickable&&named(pauseStart,tr("Edit schedule","تعديل الجدول")))
                val pauseRoute=JSONObject().put("goal",pause).put("direction","backward").put("startSequence",sequence)
                    .put("before",observation(pauseStart,listOf(tr("Edit schedule","تعديل الجدول")))).put("completed",false);routes.put(pauseRoute)
                val pauseTarget=walk(pause,startBackwards=true) { it.isCheckable&&named(it,pause) }
                check(pauseTarget==focus()&&pauseTarget.windowId==pauseStart.windowId)
                val pauseObservation=switchObservation(pause,true);observed.put(pauseObservation)
                pauseRoute.put("after",pauseObservation).put("endSequence",sequence).put("completed",true)
                val latest=runBlocking { requireNotNull(repo.dao.document(rule)).let { it.copy(payload=JSONObject(it.payload).put("readerLatestMarker","$runId:$language:$theme").toString()) }.also { repo.dao.document(it) } }
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Pause did not persist latest schedule") { runBlocking { repo.dao.document(rule)?.let { JSONObject(it.payload).toString()==JSONObject(latest.payload).put("active",false).toString() }==true } }
                waitFor("Pause state not exposed to reader") { focus()?.let { named(it,pause)&&!it.isChecked }==true }
                observed.put(switchObservation(pause,false))
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Resume did not preserve latest schedule") { runBlocking { repo.dao.document(rule)?.payload==JSONObject(latest.payload).put("active",true).toString() } }
                waitFor("Resume state not exposed to reader") { focus()?.let { named(it,pause)&&it.isChecked }==true }
                observed.put(switchObservation(pause,true))
                row.put("pauseResumePreservedLatestDocument",true)

                val correct=tr("Correct this payment","تصحيح هذا السداد")
                click(correct);waitFor("Payment correction dialog not active") { named(automation.rootInActiveWindow,tr("Correct actual payment","تصحيح السداد الفعلي")) }
                val reasonLabel=tr("Correction reason","سبب التصحيح")
                first();observed.put(observation(walk("correction reason") { it.isEditable&&named(it,reasonLabel) },listOf(reasonLabel)))
                first();click(tr("Save","حفظ"))
                val error=tr("Enter a correction reason, up to 500 characters.","اكتب سبب التصحيح، حتى ٥٠٠ حرف.")
                waitFor("Empty correction reason did not show error") { named(automation.rootInActiveWindow,error) }
                first();observed.put(observation(walk("empty correction error") { named(it,error)||it.error?.toString()==error },listOf(error)))
                val screenshot="qa03-$runId-focus-$language-$theme.png";image(screenshot);row.put("focusImage",screenshot)
                first();click(tr("Cancel","إلغاء"));returned(parentWindow,correct)
                val after=runBlocking { repo.snapshot() }
                check(financial.accounts.sortedBy { it.id }==after.accounts.sortedBy { it.id })
                check(financial.entries.sortedBy { it.id }==after.entries.sortedBy { it.id })
                check(occurrenceBefore==after.documents.single { it.id==occurrence })
                check(after.docs("occurrence").map { it.id }==listOf(expectedOccurrence))
                row.put("emptyCorrectionErrorRead",true).put("correctionCancelFocusReturned",true).put("financialRowsUnchanged",true)
                first();click(tr("Back","رجوع"))
            }
        }catch(failure:Throwable) {
            primary=failure
            runCatching { failedTree=JSONObject().put("failure",failure.toString()).put("focus",focus()?.toString()).put("root",automation.rootInActiveWindow?.toString());image("qa03-$runId-failure.png") }.exceptionOrNull()?.let(failure::addSuppressed)
        }finally {
            val restore=runCatching { runBlocking { restoreOwned(preimage) } }
            val notices=restore.getOrDefault(emptyList())
            if(restore.isSuccess)notices.forEach { id->runCatching { context.getSystemService(NotificationManager::class.java).cancel(id,0) }
                .exceptionOrNull()?.let { failure->primary?.addSuppressed(failure)?:run { primary=failure } } }
            val cleanup=runCatching {
                restore.getOrThrow()
                val after=runBlocking { repo.fingerprint() }
                File(context.filesDir,"qa03-$runId-wallet.json").writeText(JSONObject().put("before",before).put("after",after).put("exactWalletRestored",before==after).toString())
                File(context.filesDir,"qa03-$runId-preimage.json").writeText(preimage.toString())
                File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
                File(context.filesDir,"qa03-$runId-focus.json").writeText(trace.toString(2))
                failedTree?.let { File(context.filesDir,"qa03-$runId-failure.json").writeText(it.toString(2)) }
                images.forEach { (name,bytes)->File(context.filesDir,name).writeBytes(bytes) }
                check(before==after) { "Recurring reader fixture did not restore exact wallet" }
                check(checkpoint.delete()) { "Durable preimage could not be retired after restoration" }
            }
            if(restore.isSuccess)runCatching { scenario?.close() }.exceptionOrNull()?.let { close->primary?.addSuppressed(close)?:run { primary=close } }
            runCatching { automation.serviceInfo=automation.serviceInfo.apply { flags=originalFlags } }.exceptionOrNull()?.let { flags->primary?.addSuppressed(flags)?:run { primary=flags } }
            cleanup.exceptionOrNull()?.let { failure->primary?.addSuppressed(failure)?:run { primary=failure } }
            if(restore.isSuccess)runCatching { VaultJobs.install(context) }.exceptionOrNull()?.let { failure->primary?.addSuppressed(failure)?:run { primary=failure } }
        }
        primary?.let { throw it }
        check(results.length()==4&&trace.length()>0)
    }
}
