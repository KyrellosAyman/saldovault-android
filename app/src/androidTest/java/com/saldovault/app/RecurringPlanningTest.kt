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
}
