package com.saldovault.app

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.core.EntryKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class PublishedUpgradeReadbackTest {
    @Test fun readPublishedWalletAfterUpdate(): Unit = runBlocking {
        check(Build.HARDWARE in listOf("ranchu", "goldfish") && Build.SUPPORTED_ABIS.contains("x86_64"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val priorHash = requireNotNull(InstrumentationRegistry.getArguments().getString("legacyKeySha256"))
        require(priorHash.matches(Regex("[0-9a-f]{64}")))
        assertTrue(context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode > 24)
        val wallet = (context.applicationContext as VaultApp).repository.snapshot()
        val account = wallet.accounts.single { it.name == "QA published upgrade account" }
        assertEquals("EGP", account.currency)
        assertEquals(111111L, wallet.balance(account.id))
        assertEquals(1, wallet.entries.count { it.kind == EntryKind.OPENING &&
            it.postings.any { posting -> posting.accountId == account.id && posting.signedMinor == 123456L } })
        assertEquals(1, wallet.entries.count { it.kind == EntryKind.EXPENSE && it.note == "Synthetic published upgrade expense" &&
            it.postings.any { posting -> posting.accountId == account.id && posting.signedMinor == -12345L } })
        val keyFile = File(context.noBackupFilesDir, "database-key.v1")
        val hash = MessageDigest.getInstance("SHA-256").digest(keyFile.readBytes()).joinToString("") { "%02x".format(it) }
        assertTrue("The packaged upgrade must preserve the wrapped key file", hash == priorHash)
    }
}
