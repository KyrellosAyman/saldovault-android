package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * CI update-path fixture test (design B, v5, minimal data gate).
 *
 * seedCiFixtures runs while the OLD build (dev11, commit ebbb3fd7) is installed
 * and writes real domain rows through the app's own Room/SQLCipher stack
 * into the REAL encrypted wallet. The test BORROWS the Application's lazy
 * database singleton (VaultApp.database, identical in dev11 and the new build)
 * instead of opening a second instance: two independent Room/SQLCipher pools
 * initializing the same fresh encrypted file raced at first open (run #6
 * logcat: concurrent keying ops, then database is locked (code 5) at open,
 * fatal in the app's startup coroutine).
 * verifyCiFixturesAfterUpdate runs after the in-place update to the NEW build
 * and asserts every seeded field survived exactly. The verify phase performs
 * no writes, so a wiped or reseeded wallet fails closed.
 *
 * Fixture follows the real ledger invariants (core Ledger.kt JournalEntry.validate
 * and Ledger.payment, verified at both refs): >=2 postings per entry, zero-sum
 * per currency, posting currency matches the account's native currency, and the
 * category-side posting targets a real EXPENSE category account ("cifood:EGP"),
 * distinct from every account the app's own seed() can create.
 *
 * This test deliberately runs under the STOCK AndroidJUnitRunner (the shell
 * driver passes androidx.test.runner.AndroidJUnitRunner explicitly): no
 * VaultTestRunner onboarding bypass, no first-launch coverage, data layer only.
 * The SQLCipher key is never read, copied, or logged by this test.
 * Only DAO methods present in BOTH dev11 and the new build are used, so the
 * same test APK works for seeding on the old app and verifying on the new app.
 */
@RunWith(AndroidJUnit4::class)
class CiUpdateFixtureTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private var db:VaultDatabase?=null

    companion object {
        const val EXPECTED_IDENTITY="1c90d0485ccb19b47bd18e991e98e5dd"
        val BANK=AccountRow("ci-acc-bank","CI Bank البنك","EGP","ASSET",false)
        val CATEGORY=AccountRow("cifood:EGP","CI Food طعام","EGP","EXPENSE",false)
        val ENTRY=EntryRow("ci-entry-expense","ci-key-expense","EXPENSE",1761261600000L,"قهوة Coffee meeting",null,null)
        val POSTINGS=listOf(
            PostingRow("ci-post-1","ci-entry-expense","ci-acc-bank",-125050,"EGP",null),
            PostingRow("ci-post-2","ci-entry-expense","cifood:EGP",125050,"EGP","cifood:EGP")
        )
        // Real setting row, per VaultRepository.setting(): id "setting:<name>", kind "setting",
        // value one of the app's accepted theme values ("dark" is the app default, so "light" proves survival).
        val SETTING=DocumentRow("setting:theme","setting","light",1761261600000L)
        const val BANK_BALANCE_EGP=-125050L
        const val CATEGORY_BALANCE_EGP=125050L
    }

    @Before fun openDb() { db=(context.applicationContext as VaultApp).database }
    @After fun closeDb() { db=null } // borrowed application-owned DB: never close it

    @Test fun seedCiFixtures()=runBlocking {
        val dao=db!!.dao()
        assertEquals("seed must not run twice over the fixture key",0,dao.countKey(ENTRY.idempotencyKey))
        assertNull("fixture account must not pre-exist",dao.accounts().firstOrNull { it.id==BANK.id || it.id==CATEGORY.id })
        assertNull("fixture setting must not pre-exist",dao.document(SETTING.id))
        dao.account(BANK)
        dao.account(CATEGORY)
        dao.entry(ENTRY)
        dao.postings(POSTINGS)
        dao.document(SETTING)
        assertDbMeta()
        assertFixturesPresent(dao)
        assertEncryptedOnDisk()
    }

    @Test fun verifyCiFixturesAfterUpdate()=runBlocking {
        val dbFile=context.getDatabasePath("saldovault.db")
        assertTrue("wallet DB must exist after the update; a missing or empty file means data loss",dbFile.isFile&&dbFile.length()>0)
        val dao=db!!.dao()
        assertDbMeta()
        assertFixturesPresent(dao)
        assertEncryptedOnDisk()
        // Deliberately no DAO mutations here: verify never reseeds.
    }

    private fun assertDbMeta() {
        val identity=db!!.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table").use { c->c.moveToFirst();c.getString(0) }
        assertEquals("Room identity hash changed across the update",EXPECTED_IDENTITY,identity)
        val version=db!!.openHelper.readableDatabase.query("PRAGMA user_version").use { c->c.moveToFirst();c.getLong(0) }
        assertEquals("user_version must stay 1",1L,version)
        val integrity=db!!.openHelper.readableDatabase.query("PRAGMA integrity_check").use { c->c.moveToFirst();c.getString(0) }
        assertEquals("SQLCipher integrity_check failed","ok",integrity)
    }

    private fun assertEncryptedOnDisk() {
        val f=context.getDatabasePath("saldovault.db")
        val buf=ByteArray(16)
        var off=0
        f.inputStream().use { s->while(off<16) { val n=s.read(buf,off,16-off); if(n<0) break; off+=n } }
        assertEquals("wallet header must be 16 readable bytes",16,off)
        assertFalse("fixture wallet must be encrypted SQLCipher, not plaintext SQLite",buf.contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
    }

    private suspend fun assertFixturesPresent(dao:VaultDao) {
        val accounts=dao.accounts().filter { it.id==BANK.id || it.id==CATEGORY.id }.associateBy { it.id }
        assertEquals("fixture bank account row mismatch",BANK,accounts[BANK.id])
        assertEquals("fixture category account row mismatch",CATEGORY,accounts[CATEGORY.id])
        val found=dao.entries().firstOrNull { it.entry.id==ENTRY.id } ?: throw AssertionError("fixture entry missing")
        assertEquals("entry row mismatch",ENTRY,found.entry)
        assertEquals("posting set mismatch",POSTINGS.sortedBy { it.id },found.postings.sortedBy { it.id })
        assertEquals("duplicated fixture entry",1,dao.countKey(ENTRY.idempotencyKey))
        assertEquals("fixture entry count",1,dao.entries().count { it.entry.id==ENTRY.id })
        assertEquals("setting row mismatch",SETTING,dao.document(SETTING.id))
        val postings=dao.entries().flatMap { it.postings }
        assertEquals("bank balance changed across the update",BANK_BALANCE_EGP,postings.filter { it.accountId==BANK.id }.sumOf { it.signedMinor })
        assertEquals("category balance changed across the update",CATEGORY_BALANCE_EGP,postings.filter { it.accountId==CATEGORY.id }.sumOf { it.signedMinor })
    }
}
