package com.saldovault.app

import com.saldovault.app.integration.*
import org.junit.Assert.*
import org.junit.Test

class LocalizedFeedbackTest {
    @Test fun savedBackupStatusUsesCurrentLanguageWithoutExposingDiagnostics() {
        for(ar in listOf(false,true)) {
            for(stored in listOf(restoreCompleteMessage(false),restoreCompleteMessage(true)))
                assertEquals(restoreCompleteMessage(ar),backupStatusMessage(stored,ar))
            for(stored in listOf(driveConnectionMessage(false),driveConnectionMessage(true)))
                assertEquals(driveConnectionMessage(ar),backupStatusMessage(stored,ar))
            for(stored in listOf(driveAccountChangedMessage(false),driveAccountChangedMessage(true)))
                assertEquals(driveAccountChangedMessage(ar),backupStatusMessage(stored,ar))
            for(raw in listOf("java.io.IOException: PRIVATE_VALUE", "token=PRIVATE_VALUE", "Older copies were preserved")) {
                assertFalse(backupStatusMessage(raw,ar).contains("PRIVATE_VALUE"))
                assertFalse(backupStatusMessage(raw,ar,true).contains("PRIVATE_VALUE"))
                assertEquals(backupStatusMessage("",ar,true),backupStatusMessage(raw,ar,true))
            }
            assertNotEquals(backupStatusMessage(BACKUP_SECRET_UNAVAILABLE,ar),backupStatusMessage(BACKUP_SCHEDULE_INTERRUPTED,ar))
            assertNotEquals(backupStatusMessage("Reconnect Google Drive in Backup & restore",ar),backupStatusMessage("",ar))
        }
    }
    @Test fun workerNotificationsAcceptOnlyExactOwnedMessagesInEitherLanguage() {
        val en="Backup needs attention";val ar="تحتاج النسخة الاحتياطية إلى مراجعة"
        assertEquals(en,financialNotificationText(en,false));assertEquals(en,financialNotificationText(ar,false))
        assertEquals(ar,financialNotificationText(en,true));assertEquals(ar,financialNotificationText(ar,true))
        for(language in listOf(false,true)) {
            assertFalse(financialNotificationText("$en PRIVATE_VALUE",language).contains("PRIVATE_VALUE"))
            assertFalse(financialNotificationText("java.io.IOException PRIVATE_VALUE",language).contains("PRIVATE_VALUE"))
        }
    }
}
