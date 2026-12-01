package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.ReimbursementLinks
import com.saldovault.app.data.VaultDatabase
import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.fingerprint
import com.saldovault.app.data.linkReimbursement
import com.saldovault.app.data.objects
import com.saldovault.app.data.unlinkReimbursement
import com.saldovault.core.AccountType
import com.saldovault.core.Currency
import com.saldovault.core.EntryKind
import com.saldovault.core.Reimbursements
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class ReimbursementPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = Instant.parse("2026-11-01T13:00:00Z")

    private suspend fun wallet(block: suspend (VaultRepository) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java).build()
        try { block(VaultRepository(db)) } finally { db.close() }
    }

    private suspend fun seed(repo: VaultRepository): List<String> {
        repo.seed()
        repo.createAccount("Bank", Currency.EGP, AccountType.ASSET, 100_000, null, null, "bank")
        repo.postPayment("bank", "food", 60_000, EntryKind.EXPENSE, "Shared outing", date, "expense")
        repo.postPayment("bank", "food", 12_000, EntryKind.INCOME, "First repayment", date.plusSeconds(20), "partial")
        repo.postPayment("bank", "food", 28_000, EntryKind.REFUND, "Final repayment", date.plusSeconds(40), "final")
        val entries = repo.snapshot().entries.associateBy { it.idempotencyKey }
        return listOf("expense", "partial", "final").map { entries.getValue(it).id }
    }

    @Test fun linksAndUndoAreAtomicAndPreserveTheOriginalRecords() = runBlocking {
        wallet { repo ->
            val (outlay, partial, final) = seed(repo)
            val initial = repo.snapshot().entries
            val receivable = Reimbursements.account(outlay, Currency.EGP).id
            repo.linkReimbursement(outlay, outlay, 40_000, "claim")
            assertEquals(40_000L, repo.snapshot().balance(receivable))
            repo.linkReimbursement(outlay, partial, 12_000, "first")
            val anchored = repo.fingerprint()
            repo.linkReimbursement(outlay, partial, 12_000, "first")
            assertTrue(runCatching { repo.linkReimbursement(outlay, partial, 12_000, "duplicate") }.isFailure)
            assertTrue(runCatching { repo.linkReimbursement(outlay, final, 28_001, "too-high") }.isFailure)
            assertTrue(runCatching { repo.reverse(partial, "Attempt to bypass claim") }.isFailure)
            assertTrue(runCatching { repo.unlinkReimbursement("claim", "Out of order") }.isFailure)
            assertEquals(anchored, repo.fingerprint())
            repo.linkReimbursement(outlay, final, 28_000, "last")
            assertEquals(0L, repo.snapshot().balance(receivable))
            repo.unlinkReimbursement("last", "Incorrect receipt")
            assertEquals(28_000L, repo.snapshot().balance(receivable))
            repo.linkReimbursement(outlay, final, 28_000, "relink")
            repo.unlinkReimbursement("relink", "Unlink final")
            repo.unlinkReimbursement("first", "Unlink first")
            repo.unlinkReimbursement("claim", "Unlink claim")
            val after = repo.snapshot()
            assertEquals(0L, after.balance(receivable))
            assertEquals(80_000L, after.balance("bank"))
            assertTrue(after.entries.containsAll(initial))
            assertTrue(ReimbursementLinks.active(after).isEmpty())
        }
    }

    @Test fun restoreChecksOwnedJournalsBeforeReplacingAnotherWallet() = runBlocking {
        wallet { repo ->
            val (outlay, partial) = seed(repo)
            repo.linkReimbursement(outlay, outlay, 40_000, "claim")
            repo.linkReimbursement(outlay, partial, 12_000, "first")
            val serialized = repo.exportJson()
            try {
                wallet { target ->
                    target.seed()
                    target.restoreJson(serialized)
                    val snapshot = target.snapshot()
                    assertEquals(28_000L, snapshot.balance(Reimbursements.account(outlay, Currency.EGP).id))
                    assertEquals(2, ReimbursementLinks.active(snapshot).size)
                    val anchored = target.fingerprint()
                    val backup = JSONObject(String(serialized, Charsets.UTF_8))
                    assertEquals(3, backup.getInt("schema"))
                    val row = backup.getJSONArray("documents").objects().single { it.getString("id") == "reimbursement:first" }
                    row.put("payload", JSONObject(row.getString("payload")).put("minor", 12_001).toString())
                    val tampered = runCatching { target.restoreJson(backup.toString().toByteArray()) }
                    assertTrue(tampered.isFailure)
                    assertEquals(anchored, target.fingerprint())
                }
            } finally { serialized.fill(0) }
        }
    }
}
