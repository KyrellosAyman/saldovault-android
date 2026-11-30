package com.saldovault.app

import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.core.EntryKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

private const val upgradeAccountName = "QA published upgrade account"
private const val upgradeExpenseNote = "Synthetic published upgrade expense"
private const val upgradeMarker = "qa-published-v24-key-hash"

@RunWith(AndroidJUnit4::class)
class PublishedUpgradeFixtureTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val marker get() = File(context.noBackupFilesDir, upgradeMarker)

    @Test fun seedPublishedWalletThroughItsUi() {
        requireEmulator()
        assertEquals(24L, context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
        check(!marker.exists())
        val activity = instrumentation.startActivitySync(Intent(Intent.ACTION_MAIN)
            .setClassName(context.packageName, "com.saldovault.app.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            click("Create account")
            edit(0, upgradeAccountName)
            edit(1, "1234.56")
            click("Save")
            waitFor("closed account editor") { nodes -> nodes.none { it.isEditable } }
            click("Add entry")
            edit(0, "123.45")
            edit(1, upgradeExpenseNote)
            click("Save")
            waitFor("closed entry editor") { nodes -> nodes.none { it.isEditable } }
            marker.writeBytes(publishedKeyHash(context.noBackupFilesDir))
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun click(label: String) = waitFor(label) { nodes ->
        nodes.filter { it.text?.toString() == label || it.contentDescription?.toString() == label }
            .any { node -> generateSequence(node) { it.parent }.take(6)
                .any { it.isClickable && it.isEnabled && it.performAction(AccessibilityNodeInfo.ACTION_CLICK) } }
    }

    private fun edit(index: Int, value: String) = waitFor("editable field $index") { nodes ->
        val field = nodes.filter { it.isEditable && it.isVisibleToUser }
            .sortedBy { node -> Rect().also(node::getBoundsInScreen).top }.getOrNull(index)
        field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }) == true
    }

    private fun waitFor(description: String, action: (List<AccessibilityNodeInfo>) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 30_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            if (root?.packageName?.toString() == context.packageName && action(descendants(requireNotNull(root)))) return
            SystemClock.sleep(200)
        }
        error("Published v24 fixture timed out at $description")
    }

    private fun descendants(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> = buildList {
        val next = ArrayDeque<AccessibilityNodeInfo>()
        next.add(root)
        while (next.isNotEmpty()) {
            val node = next.removeFirst()
            add(node)
            for (index in 0 until node.childCount) node.getChild(index)?.let(next::addLast)
        }
    }
}

@RunWith(AndroidJUnit4::class)
class PublishedUpgradeReadbackTest {
    @Test fun readPublishedWalletAfterUpdate() = runBlocking {
        requireEmulator()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode > 24)
        val wallet = (context.applicationContext as VaultApp).repository.snapshot()
        val account = wallet.accounts.single { it.name == upgradeAccountName }
        assertEquals("EGP", account.currency)
        assertEquals(111111L, wallet.balance(account.id))
        assertEquals(1, wallet.entries.count { it.kind == EntryKind.OPENING &&
            it.postings.any { posting -> posting.accountId == account.id && posting.signedMinor == 123456L } })
        assertEquals(1, wallet.entries.count { it.kind == EntryKind.EXPENSE && it.note == upgradeExpenseNote &&
            it.postings.any { posting -> posting.accountId == account.id && posting.signedMinor == -12345L } })
        assertArrayEquals(File(context.noBackupFilesDir, upgradeMarker).readBytes(), publishedKeyHash(context.noBackupFilesDir))
    }
}

private fun requireEmulator() {
    check(Build.HARDWARE in listOf("ranchu", "goldfish") && Build.SUPPORTED_ABIS.contains("x86_64"))
}

private fun publishedKeyHash(folder: File) = MessageDigest.getInstance("SHA-256")
    .digest(File(folder, "database-key.v1").readBytes())
