package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test

class SetupAndAuthorizationTest {
    @Test fun accountNameValidationExplainsTheExistingLimitInBothLanguages() {
        val raw="Use an account name from 1 to 80 characters."
        assertEquals(raw,operationFailureMessage(raw,false))
        assertEquals("استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً.",operationFailureMessage(raw,true))
    }
    @Test fun amountValidationUsesTheExistingArabicGuidance() {
        val raw="Use an exact amount with at most two decimal places"
        assertEquals(raw,operationFailureMessage(raw,false))
        assertEquals("استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر.",operationFailureMessage(raw,true))
    }
    @Test fun instrumentValidationHasLocalizedGuidance() {
        for(raw in listOf("Use cash or debit with an asset account, and credit with a liability.","Use only the last four card digits.","Use short nicknames, without card numbers, PINs or passwords.","Restore the account before editing its payment methods.")) {
            assertEquals(raw,operationFailureMessage(raw,false));assertNotEquals(raw,operationFailureMessage(raw,true))
        }
    }
    @Test fun accountRetryConflictHasLocalizedAction() {
        val message="This account was already saved with different details. Open it from Accounts."
        assertEquals(message,operationFailureMessage(message,false))
        assertEquals("حُفظ هذا الحساب ببيانات مختلفة. افتحه من الحسابات.",operationFailureMessage(message,true))
    }
    @Test fun setupRequestsOnlyRequiredAccessInExplicitGroups() {
        assertEquals(listOf(listOf("android.permission.READ_SMS","android.permission.RECEIVE_SMS"),listOf("android.permission.RECORD_AUDIO")),AccessPlan.groups(28))
        assertEquals(2,AccessPlan.groups(32).size)
        assertEquals(listOf("android.permission.POST_NOTIFICATIONS"),AccessPlan.groups(33).last())
        assertEquals(3,AccessPlan.groups(36).size)
        assertFalse(AccessPlan.groups(36).flatten().any { "SEND_SMS" in it||"WRITE_SMS" in it })
    }
    @Test fun setupRequestsOnlySelectedGroupsInTheExistingOrder() {
        for(api in listOf(28,32,33,36)) {
            val all=AccessPlan.groups(api)
            for(mask in 0..7) {
                val selected=all.filterIndexed { index,_->mask and (1 shl index)!=0 }.map { it.first() }.toSet()
                assertEquals(all.filter { it.first() in selected },AccessPlan.groups(api,selected))
            }
        }
        assertTrue(AccessPlan.groups(36,emptySet()).isEmpty())
        assertEquals(listOf(listOf("android.permission.RECORD_AUDIO")),AccessPlan.groups(36,setOf("android.permission.RECORD_AUDIO")))
    }
    @Test fun backupSecretBoundaryHasSpecificLocalizedGuidance() {
        assertNotNull(recoverySecretError("",false));assertNotNull(recoverySecretError("12345678901",true))
        assertNull(recoverySecretError("123456789012",false))
        assertTrue(recoverySecretError("",false)!!.contains("12"))
        assertTrue(recoverySecretError("",true)!!.contains("١٢"))
    }
    @Test fun oauthCancellationIsNotMisrepresentedAsConfigurationFailure() {
        assertTrue(googleAuthorizationMessage(null,true,false).contains("cancelled"))
        assertTrue(googleAuthorizationMessage(16,false,false).contains("cancelled"))
        assertTrue(googleAuthorizationMessage(12501,false,false).contains("cancelled"))
        assertFalse(googleAuthorizationMessage(10,false,false).contains("cancelled"))
    }
    @Test fun developerErrorNeedsRegistrationNotRepeatedNetworkRetries() {
        val message=googleAuthorizationMessage(10,false,false)
        assertTrue(message.contains("setup"));assertTrue(message.contains("code 10"))
        assertTrue(googleAuthorizationMessage(10,false,true).contains("غير مكتمل"))
    }
    @Test fun genericRequirementsNeverReachTheUserAsTechnicalMessages(){
        assertEquals("Check the details and try again.",operationFailureMessage("Failed requirement.",false))
        assertEquals("تحقق من البيانات وحاول مجدداً.",operationFailureMessage(null,true))
        assertEquals("Choose an account",operationFailureMessage("Choose an account",false))
    }
    @Test fun otherAuthFailuresHaveNonSecretDiagnosticCodesAndActions() {
        assertTrue(googleAuthorizationMessage(7,false,false).contains("connection"))
        assertTrue(googleAuthorizationMessage(4,false,false).contains("account"))
        assertTrue(googleAuthorizationMessage(17,false,false).contains("Play services"))
        assertTrue(googleAuthorizationMessage(99,false,false).contains("99"))
        assertTrue(googleAuthorizationMessage(null,false,false).contains("Retry"))
    }
    @Test fun splitInvalidDateGuidanceIsLocalized() {
        val message="Enter a valid date in YYYY-MM-DD format."
        assertEquals(message,operationFailureMessage(message,false))
        assertEquals("أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم.",operationFailureMessage(message,true))
    }
    @Test fun splitValidationIdentifiesTheMissingNoteAndFutureDate() {
        for((en,ar)in listOf(
            "Enter a merchant or note." to "اكتب اسم التاجر أو ملاحظة.",
            "Choose today or an earlier date." to "اختر تاريخ اليوم أو تاريخاً سابقاً."
        )) { assertEquals(en,operationFailureMessage(en,false));assertEquals(ar,operationFailureMessage(en,true)) }
    }
    @Test fun reconciliationReasonHasLocalizedActionableGuidance() {
        val message="A statement reference or reason is required"
        assertEquals(message,operationFailureMessage(message,false))
        assertEquals("اكتب مرجع كشف الحساب أو سبب المطابقة.",operationFailureMessage(message,true))
    }
    @Test fun correctionValidationHasLocalizedActionableGuidance() {
        for((en,ar) in listOf(
            "Enter a correction reason, up to 500 characters." to "اكتب سبب التصحيح، حتى ٥٠٠ حرف.",
            "Choose an active category" to "اختر فئة نشطة."
        )) { assertEquals(en,operationFailureMessage(en,false));assertEquals(ar,operationFailureMessage(en,true)) }
    }
    @Test fun concurrentRestoreWriteHasLocalizedRecoveryGuidance() {
        val message="Your records changed while the backup was being checked. Nothing was replaced. Retry restore."
        assertEquals(message,operationFailureMessage(message,false))
        assertEquals("تغيرت بياناتك أثناء التحقق من النسخة. لم تُستبدل أي بيانات. أعد محاولة الاستعادة.",operationFailureMessage(message,true))
    }
    @Test fun integerOverflowHasLocalizedActionableGuidance() {
        for(raw in listOf("long overflow","BigInteger out of long range","Balance exceeds supported integer range")) {
            assertEquals("This amount exceeds the supported range. Use a smaller amount.",operationFailureMessage(raw,false))
            assertEquals("المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر.",operationFailureMessage(raw,true))
        }
    }
    @Test fun categoryValidationHasArabicActionsWithoutChangingEnglish() {
        for((en,ar) in listOf(
            "Enter an English name of 1 to 60 characters." to "اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً.",
            "Enter an Arabic name of 1 to 60 characters." to "اكتب اسماً بالعربية من حرف إلى ٦٠ حرفاً.",
            "Enter a colour as #RRGGBB, for example #D9B76A." to "اكتب لوناً بصيغة \u2066#RRGGBB\u2069، مثل \u2066#D9B76A\u2069.",
            "A category with this name already exists" to "توجد فئة بهذا الاسم بالفعل. اختر اسماً آخر."
        )) { assertEquals(en,operationFailureMessage(en,false));assertEquals(ar,operationFailureMessage(en,true)) }
    }

    @Test fun recurringValidationGivesLocalizedCorrectionActions() {
        for((en,ar)in listOf(
            "Enter a recurring expense name." to "اكتب اسماً للمصروف المتكرر.",
            "Enter an amount greater than zero." to "اكتب مبلغاً أكبر من صفر.",
            "Enter a repeat interval from 1 to 365." to "اكتب فترة تكرار من ١ إلى ٣٦٥.",
            "Enter a valid time in HH:mm format." to "اكتب وقتاً صحيحاً بصيغة ساعة:دقيقة.",
            "Enter reminder days from 0 to 90." to "اكتب مهلة تنبيه من ٠ إلى ٩٠ يوماً."
        )) { assertEquals(en,operationFailureMessage(en,false));assertEquals(ar,operationFailureMessage(en,true)) }
    }

    @Test fun missingPersonalImageGivesLocalizedRetryAction() {
        assertEquals("Choose your personal image again.",operationFailureMessage("Personal icon is missing",false))
        assertEquals("اختر صورتك الشخصية مجدداً.",operationFailureMessage("Personal icon is missing",true))
    }
    @Test fun personalImageErrorsHaveArabicRecoveryActions() {
        for((en,ar)in listOf(
            "Choose an image smaller than 4 MB" to "اختر صورة أصغر من ٤ ميجابايت.",
            "Choose a PNG, WebP or JPEG image" to "اختر صورة بصيغة PNG أو WebP أو JPEG.",
            "Image could not be decoded" to "تعذر قراءة الصورة. اختر صورة أخرى."
        )) { assertEquals(en,operationFailureMessage(en,false));assertEquals(ar,operationFailureMessage(en,true)) }
    }

    @Test fun planValidationGivesLocalizedCorrectionActions() {
        for((en,ar)in listOf(
            "Use a name from 1 to 80 characters." to "استخدم اسماً من حرف إلى ٨٠ حرفاً.",
            "Allocate between zero and the target amount." to "خصص مبلغاً من صفر حتى المبلغ المستهدف."
        )) { assertEquals(en,operationFailureMessage(en,false));assertEquals(ar,operationFailureMessage(en,true)) }
    }

}
