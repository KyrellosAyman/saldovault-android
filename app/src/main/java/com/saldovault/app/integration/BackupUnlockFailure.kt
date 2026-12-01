package com.saldovault.app.integration

import com.saldovault.core.FramedBackup
import javax.crypto.BadPaddingException

/** Authentication failures occur before replacement; provider diagnostics stay out of the UI. */
class BackupUnlockFailure(cause:Throwable):IllegalArgumentException(backupUnlockMessage(false),cause)

internal fun backupAuthenticationFailed(error:Throwable):Boolean {
    var cause:Throwable?=error
    repeat(8) {
        if(cause is BadPaddingException || cause is FramedBackup.InvalidRecoveryKey)return true
        cause=cause?.cause
    }
    return false
}

internal fun backupUnlockMessage(arabic:Boolean)=if(arabic)
    "تعذّر فتح النسخة. تحقّق من سر الاستعادة والملف. لم تُستبدل بياناتك الحالية."
else "The backup could not be unlocked. Check the recovery secret and file. Your current records were not replaced."
