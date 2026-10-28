package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RecurringPlanningTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="recurring-${UUID.randomUUID()}.db"
    private val key=ByteArray(32).also(SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var planning:PlanningService
    private val today=LocalDate.now(ZoneId.of("Africa/Cairo"))

    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        open()
        repo=VaultRepository(db);repo.seed();planning=PlanningService(repo)
        repo.createAccount("Recurring bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821","bank")
        repo.createAccount("Mortgage",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,"loan")
    }
    private fun open() {
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        repo=VaultRepository(db);planning=PlanningService(repo)
    }
    @After fun cleanup(){db.close();context.deleteDatabase(name);key.fill(0)}

    @Test fun recurrenceCountAndWeekdaysSurviveEncryptedStorageAndReopen()=runBlocking {
        val rule=Recurrence("weekdays",today,unit=RepeatUnit.SELECTED_WEEKDAYS,maxCount=4,
            weekdays=setOf(DayOfWeek.MONDAY,DayOfWeek.FRIDAY))
        planning.create("Weekly bill","bank","housing",2500,rule,auto=false)
        var saved=PlanCodec.recurrence(rule.id,JSONObject(repo.dao.document(rule.id)!!.payload))
        assertEquals(rule,saved)
        assertEquals(4,repo.snapshot().docs("occurrence").size)
        db.close()
        open()
        saved=PlanCodec.recurrence(rule.id,JSONObject(repo.dao.document(rule.id)!!.payload))
        assertEquals(rule,saved)
        planning.sync(Instant.now().plusSeconds(86400))
        assertEquals(4,repo.snapshot().docs("occurrence").size)
        assertEquals(100000L,repo.snapshot().balance("bank"))
        assertFalse(repo.snapshot().entries.any { it.kind==EntryKind.INSTALLMENT })
    }

    @Test fun pausedScheduleStopsPreparationAndResumeKeepsOriginalAnchor()=runBlocking {
        val rule=Recurrence("pause",today.withDayOfMonth(1),unit=RepeatUnit.MONTH_LAST_DAY,maxCount=8)
        planning.create("Month end","bank","housing",1000,rule,auto=false)
        val row=repo.dao.document(rule.id)!!
        repo.dao.document(row.copy(payload=JSONObject(row.payload).put("active",false).toString()))
        val before=repo.snapshot().docs("occurrence")
        planning.sync(Instant.now().plusSeconds(180*86400))
        assertEquals(before,repo.snapshot().docs("occurrence"))
        repo.dao.document(row)
        planning.sync(Instant.now().plusSeconds(180*86400))
        val dates=repo.snapshot().docs("occurrence").map { LocalDate.parse(JSONObject(it.payload).getString("localDate")) }
        assertEquals(8,dates.size);assertEquals(dates.size,dates.distinct().size)
        assertTrue(dates.all { it.dayOfMonth==it.lengthOfMonth() })
    }

    @Test fun editsKeepOverduePaidPartialAndVoidedHistoryAndRescheduleFutureSlots()=runBlocking {
        val rule=Recurrence("edit",today.minusDays(2),unit=RepeatUnit.DAYS,maxCount=8)
        planning.create("Original bill","bank","housing",1000,rule,auto=false,loanAccount="loan")
        fun row(date:LocalDate)=runBlocking { repo.snapshot().docs("occurrence").single { JSONObject(it.payload).getString("localDate")==date.toString() } }
        planning.settle(row(today.minusDays(2)).id,"paid",1000,0,0,Instant.now(),separatePayment=true)
        planning.settle(row(today.plusDays(1)).id,"partial",250,10,5,Instant.now(),separatePayment=true)
        planning.settle(row(today.plusDays(2)).id,"early-paid",1000,0,0,Instant.now(),separatePayment=true)
        planning.settle(row(today.plusDays(3)).id,"voided",100,0,0,Instant.now(),separatePayment=true)
        planning.voidPayment(row(today.plusDays(3)).id,"voided","Wrong installment")
        val before=repo.snapshot();val now=Instant.now()
        val protected=before.docs("occurrence").filter { JSONObject(it.payload).let { j->j.getLong("dueAt")<=now.toEpochMilli()||j.getJSONArray("allocations").length()>0 } }
        val mutable=before.docs("occurrence").filter { it !in protected }
        val changed=rule.copy(time=LocalTime.of(13,15),zone=ZoneId.of("America/New_York"))
        planning.create("Updated bill","bank","utilities",2000,changed,auto=false,loanAccount="loan")
        protected.forEach { assertEquals("Historical occurrence changed",it,repo.dao.document(it.id)) }
        mutable.forEach { original->
            val updated=repo.dao.document(original.id)!!;val j=JSONObject(updated.payload)
            val date=LocalDate.parse(j.getString("localDate"))
            assertEquals(2000L,j.getLong("expectedMinor"));assertEquals("Updated bill",j.getString("name"))
            assertEquals(changed.between(date,date).single().dueAt.toEpochMilli(),j.getLong("dueAt"))
            assertEquals(2,j.getInt("ruleVersion"))
        }
        assertEquals(before.entries,repo.snapshot().entries)
        assertEquals(2,JSONObject(repo.dao.document(rule.id)!!.payload).getInt("version"))
        val saved=repo.fingerprint()
        planning.create("Updated bill","bank","utilities",2000,changed,auto=false,loanAccount="loan")
        assertEquals("Edit retry changed durable state",saved,repo.fingerprint())
    }

    @Test fun changingPatternRemovesOnlyObsoleteFutureForecastsWithoutPastBackfill()=runBlocking {
        val rule=Recurrence("pattern",today.minusDays(10),unit=RepeatUnit.WEEKS,maxCount=8)
        planning.create("Weekly bill","bank","housing",1000,rule,auto=false)
        val now=Instant.now();val old=repo.snapshot().docs("occurrence")
        val historical=old.filter { JSONObject(it.payload).getLong("dueAt")<=now.toEpochMilli() }
        val changed=rule.copy(unit=RepeatUnit.DAYS,every=3)
        planning.create("Every three days","bank","housing",2000,changed,auto=false)
        historical.forEach { assertEquals(it,repo.dao.document(it.id)) }
        val after=repo.snapshot().docs("occurrence")
        val added=after.filter { row->old.none { it.id==row.id } }
        assertTrue("Expected replacement future dates",added.isNotEmpty())
        assertTrue("An edited pattern backfilled past obligations",added.all { JSONObject(it.payload).getLong("dueAt")>=now.toEpochMilli() })
        old.filter { it !in historical }.forEach { previous->
            val date=LocalDate.parse(JSONObject(previous.payload).getString("localDate"))
            if(changed.between(date,date).isEmpty())assertNull("Obsolete future forecast survived",repo.dao.document(previous.id))
        }
        assertEquals(after.map { JSONObject(it.payload).getString("localDate") }.distinct().size,after.size)
        assertFalse(repo.snapshot().entries.any { it.kind==EntryKind.INSTALLMENT })
    }

    @Test fun replayTimeChangesReopenAndEncryptedRestoreKeepOccurrenceAndPostingIdentities()=runBlocking {
        val now=Instant.now()
        val rule=Recurrence("replay",today,unit=RepeatUnit.MONTH_LAST_DAY,maxCount=6)
        planning.create("Replay bill","bank","housing",1000,rule,auto=false)
        planning.sync(now.plusSeconds(365*86400))
        val first=repo.snapshot().docs("occurrence").minBy { JSONObject(it.payload).getLong("dueAt") }
        planning.settle(first.id,"same-payment",250,10,5,now)
        val before=repo.snapshot();assertEquals(6,before.docs("occurrence").size)
        val password="Synthetic recurring backup".toCharArray()
        val encrypted=DriveBackup(repo).encrypted(password.copyOf())
        try {
            db.close();open()
            for(zone in listOf("Pacific/Auckland","America/New_York","Africa/Cairo")) {
                repo.setting("homeTimezone",zone)
                for(at in listOf(now,now.minusSeconds(86400),now.plusSeconds(86400)))planning.sync(at)
            }
            DriveBackup(repo).restore(encrypted,password.copyOf())
            repeat(3){planning.sync(now.plusSeconds(365*86400));planning.settle(first.id,"same-payment",250,10,5,now)}
            val after=repo.snapshot()
            assertEquals(before.docs("occurrence").sortedBy { it.id },after.docs("occurrence").sortedBy { it.id })
            assertEquals(before.entries.sortedBy { it.id },after.entries.sortedBy { it.id })
            assertEquals(before.accounts.sortedBy { it.id },after.accounts.sortedBy { it.id })
            assertEquals(before.balance("bank"),after.balance("bank"))
        }finally{encrypted.fill(0);password.fill('\u0000')}
    }

    @Test fun earlierSameDayTimePreservesOriginalSlotAndUpdatesLaterDates()=runBlocking {
        val date=LocalDate.now(ZoneOffset.UTC)
        val rule=Recurrence("earlier-time",date,LocalTime.MAX,ZoneOffset.UTC,unit=RepeatUnit.DAYS,maxCount=3)
        planning.create("Later today","bank","housing",1000,rule,auto=false)
        val before=repo.snapshot()
        val todayRow=before.docs("occurrence").single { JSONObject(it.payload).getString("localDate")==date.toString() }
        val tomorrowRow=before.docs("occurrence").single { JSONObject(it.payload).getString("localDate")==date.plusDays(1).toString() }
        assertTrue(Instant.ofEpochMilli(JSONObject(todayRow.payload).getLong("dueAt"))>Instant.now())
        val changed=rule.copy(time=LocalTime.MIN)
        planning.create("Earlier time","bank","utilities",2000,changed,auto=false)
        assertEquals("Editing a future slot must not make it retroactively overdue",todayRow,repo.dao.document(todayRow.id))
        val next=JSONObject(repo.dao.document(tomorrowRow.id)!!.payload)
        assertEquals(2000L,next.getLong("expectedMinor"))
        assertEquals(date.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),next.getLong("dueAt"))
        assertEquals(3,repo.snapshot().docs("occurrence").size)
        assertEquals(before.entries,repo.snapshot().entries)
    }

    @Test fun invalidEditIsAtomicAndDoesNotUnpauseSchedule()=runBlocking {
        val rule=Recurrence("invalid-edit",today,unit=RepeatUnit.DAYS,maxCount=4)
        planning.create("Original bill","bank","housing",1000,rule,auto=false)
        val row=repo.dao.document(rule.id)!!
        repo.dao.document(row.copy(payload=JSONObject(row.payload).put("active",false).toString()))
        val original=repo.fingerprint()
        assertTrue(runCatching { planning.create("Invalid bill","bank","missing-category",2000,rule,auto=false) }.isFailure)
        assertEquals("Invalid edit changed encrypted records",original,repo.fingerprint())
        planning.create("Paused edit","bank","housing",2000,rule,auto=false)
        assertFalse(JSONObject(repo.dao.document(rule.id)!!.payload).getBoolean("active"))
    }
}

/** Two explicit invocations around an actual reboot; owns only this private synthetic database. */
@RunWith(AndroidJUnit4::class)
class RecurringRebootPhase {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName="qa-rec02-reboot.db"
    private val keyFile=java.io.File(context.filesDir,"qa-rec02-reboot.key")
    private val receipt=java.io.File(context.filesDir,"qa-rec02-reboot.json")
    private fun open(key:ByteArray):VaultDatabase {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        System.loadLibrary("sqlcipher")
        return Room.databaseBuilder(context,VaultDatabase::class.java,databaseName)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
    }
    @Test fun prepare()=runBlocking {
        check(!keyFile.exists()&&!receipt.exists()&&!context.getDatabasePath(databaseName).exists())
        val key=ByteArray(32).also(SecureRandom()::nextBytes);val db=open(key)
        try {
            keyFile.writeBytes(key)
            val repo=VaultRepository(db);repo.seed()
            repo.createAccount("Reboot bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"bank")
            val now=Instant.now();val planning=PlanningService(repo)
            planning.create("Reboot bill","bank","housing",1000,Recurrence("reboot",now.atZone(ZoneId.of("Africa/Cairo")).toLocalDate(),unit=RepeatUnit.DAYS,maxCount=4),auto=false)
            val first=repo.snapshot().docs("occurrence").minBy { JSONObject(it.payload).getLong("dueAt") }
            planning.settle(first.id,"reboot-payment",250,10,5,now)
            planning.sync(now.plusSeconds(365*86400))
            receipt.writeText(JSONObject().put("fingerprint",repo.fingerprint()).put("syncAt",now.plusSeconds(365*86400).toEpochMilli()).put("paidAt",now.toEpochMilli()).put("occurrence",first.id).toString())
            assertEquals(4,repo.snapshot().docs("occurrence").size)
        }finally{db.close();key.fill(0)}
    }
    @Test fun verifyAfterReboot()=runBlocking {
        val key=keyFile.readBytes();val db=open(key)
        try {
            val expected=JSONObject(receipt.readText());val repo=VaultRepository(db)
            assertEquals("Reboot lost encrypted state",expected.getString("fingerprint"),repo.fingerprint())
            val planning=PlanningService(repo);val at=Instant.ofEpochMilli(expected.getLong("syncAt"))
            repeat(3){planning.sync(at);planning.sync(at.minusSeconds(86400));planning.settle(expected.getString("occurrence"),"reboot-payment",250,10,5,Instant.ofEpochMilli(expected.getLong("paidAt")))}
            assertEquals("Worker replay after reboot changed identities",expected.getString("fingerprint"),repo.fingerprint())
            assertEquals(4,repo.snapshot().docs("occurrence").size)
            assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.INSTALLMENT })
        }finally{db.close();key.fill(0)}
        assertTrue(context.deleteDatabase(databaseName));assertTrue(keyFile.delete());assertTrue(receipt.delete())
    }
}
