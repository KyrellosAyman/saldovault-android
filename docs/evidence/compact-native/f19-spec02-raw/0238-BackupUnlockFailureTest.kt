package com.saldovault.app

import com.saldovault.app.integration.*
import org.junit.Test
import org.junit.Assert.*
import java.io.IOException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException

class BackupUnlockFailureTest {
    @Test fun wrappedAuthenticationDiagnosticsBecomeActionableInBothLanguages() {
        val provider=IOException("read failed",AEADBadTagException("OPENSSL_internal:BAD_DECRYPT"))
        assertTrue(backupAuthenticationFailed(provider))
        assertTrue(backupAuthenticationFailed(BadPaddingException("provider-specific error")))
        val english=backupUnlockMessage(false);val arabic=backupUnlockMessage(true)
        assertTrue(english.contains("recovery secret"));assertTrue(english.contains("not replaced"))
        assertTrue(arabic.contains("سر الاستعادة"));assertTrue(arabic.contains("لم تُستبدل"))
        assertFalse(english.contains("OPENSSL"));assertFalse(arabic.contains("BAD_DECRYPT"))
        assertSame(provider,BackupUnlockFailure(provider).cause)
    }
    @Test fun ordinaryIoAndValidationErrorsAreNotMisreportedAsWrongSecrets() {
        assertFalse(backupAuthenticationFailed(IOException("storage unavailable")))
        assertFalse(backupAuthenticationFailed(IllegalArgumentException("newer ledger write")))
        val first=IOException("first");val second=IOException("second",first);first.initCause(second)
        assertFalse(backupAuthenticationFailed(first))
    }
}
