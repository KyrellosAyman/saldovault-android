package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.SplitTemplates
import com.saldovault.app.data.VaultDatabase
import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.fingerprint
import com.saldovault.app.data.objects
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class SplitTemplatePersistenceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private suspend fun withWallet(read:suspend (VaultRepository)->Unit) {
        val db=Room.inMemoryDatabaseBuilder(context,VaultDatabase::class.java).build()
        try { read(VaultRepository(db)) } finally { db.close() }
    }
    private val test=SplitTemplate("shared","Shared meal","cash",Currency.EGP,"Cafe",SplitMode.PERCENTAGE,
        listOf(SplitTemplatePart("food",3333),SplitTemplatePart("groceries",6667)))

    @Test fun templatesRoundTripAndEditsLeavePostedSplitsIntact()=runBlocking {
        withWallet { repo->
            repo.seed()
            repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,10_000,PaymentMethod.CASH,null,"cash")
            val initial=repo.snapshot().entries
            SplitTemplates.save(repo,test)
            val saved=repo.snapshot().docs("splitTemplate").single()
            assertEquals(test,SplitTemplates.read(saved))
            assertEquals(initial,repo.snapshot().entries)
            repo.split("cash",test.allocate(Money(499,Currency.EGP)),"Shared meal",Instant.now(),"test-split")
            val posted=repo.snapshot().entries
            SplitTemplates.save(repo,test.copy(name="Updated"))
            withWallet { target->
                val backup=repo.exportJson()
                try { target.restoreJson(backup) } finally { backup.fill(0) }
                assertEquals("Updated",SplitTemplates.read(target.snapshot().docs("splitTemplate").single()).name)
                assertEquals(posted.map { it.id }.toSet(),target.snapshot().entries.map { it.id }.toSet())
                assertEquals(9501L,target.snapshot().balance("cash"))
            }
            SplitTemplates.remove(repo,test.id)
            assertTrue(repo.snapshot().docs("splitTemplate").isEmpty())
            assertEquals(posted,repo.snapshot().entries)
        }
    }

    @Test fun malformedTemplateCannotReplaceDestinationWallet()=runBlocking {
        withWallet { repo->
            repo.seed()
            repo.createAccount("Cash",Currency.EGP,AccountType.ASSET,10_000,PaymentMethod.CASH,null,"cash")
            SplitTemplates.save(repo,test)
            val before=repo.fingerprint()
            val export=repo.exportJson()
            val document=try { JSONObject(String(export,Charsets.UTF_8)) } finally { export.fill(0) }
            val row=document.getJSONArray("documents").objects().single { it.getString("kind")=="splitTemplate" }
            row.put("payload",JSONObject(row.getString("payload")).put("account","absent").toString())
            val result=runCatching { repo.restoreJson(document.toString().toByteArray(Charsets.UTF_8)) }
            assertTrue(result.isFailure)
            assertEquals(before,repo.fingerprint())
        }
    }
}
