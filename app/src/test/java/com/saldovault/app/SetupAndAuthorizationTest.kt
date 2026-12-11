package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test

class SetupAndAuthorizationTest {
    @Test fun allKnownOperationGuidanceFollowsEitherStoredLanguage() {
        val messages=listOf(
            "Enter a valid number." to "أدخل رقماً صالحاً.",
            "Cannot divide by zero." to "لا يمكن القسمة على صفر.",
            "The result must be greater than zero." to "يجب أن تكون النتيجة أكبر من صفر.",
            "Enter a template name." to "اكتب اسم النموذج.",
            "Percentages must total 100%." to "يجب أن يكون مجموع النسب ١٠٠٪.",
            "The total must equal the fixed template amount." to "يجب أن يطابق الإجمالي المبلغ الثابت في النموذج.",
            "The total is too small to allocate every category." to "الإجمالي أقل من المبلغ اللازم لتوزيعه على كل الفئات.",
            "Original source is unavailable." to "المصدر الأصلي غير متاح.",
            "Choose a receiving account." to "اختر حساب الاستلام.",
            "The possible receipts changed. Reopen this sale and review it again." to "تغيرت المتحصلات المحتملة. أعد فتح البيع وراجعها مجدداً.",
            "Review the exact current possible receipts before recording separate proceeds" to "راجع المتحصلات المحتملة قبل تسجيل متحصلات مستقلة.",
            "The holding changed; review it again" to "تغير الأصل. راجعه مجدداً.",
            "Use the holding's original correction workflow." to "صحح القيد من صفحة الأصول.",
            "Statement date cannot be in the future." to "لا يمكن أن يكون تاريخ الكشف في المستقبل.",
            "Due date must be after the statement date." to "يجب أن يكون تاريخ الاستحقاق بعد تاريخ الكشف.",
            "Use a non-negative statement balance and a minimum no greater than that balance." to "أدخل رصيد كشف غير سالب وحداً أدنى لا يتجاوز هذا الرصيد.",
            "Repayment details changed. Cancel and review the allocation again." to "تغيرت بيانات السداد. ألغِ العملية وراجع التخصيص مجدداً.",
            "Choose a confirmed card repayment" to "اختر سداداً مؤكداً للبطاقة.",
            "This payment is already allocated" to "خُصص هذا السداد بالفعل. اختر سداداً آخر.",
            "Undo excess statement allocations before reducing this balance" to "ألغِ التخصيصات الزائدة قبل تخفيض رصيد الكشف.",
            "Enter an English name of 1 to 60 characters." to "اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً.",
            "Enter an Arabic name of 1 to 60 characters." to "اكتب اسماً بالعربية من حرف إلى ٦٠ حرفاً.",
            "Use an account name from 1 to 80 characters." to "استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً.",
            "Enter a colour as #RRGGBB, for example #D9B76A." to "اكتب لوناً بصيغة ⁦#RRGGBB⁩، مثل ⁦#D9B76A⁩.",
            "A category with this name already exists" to "توجد فئة بهذا الاسم بالفعل. اختر اسماً آخر.",
            "Choose an image smaller than 4 MB" to "اختر صورة أصغر من ٤ ميجابايت.",
            "Choose a PNG, WebP or JPEG image" to "اختر صورة بصيغة PNG أو WebP أو JPEG.",
            "Image could not be decoded" to "تعذر قراءة الصورة. اختر صورة أخرى.",
            "This account was already saved with different details. Open it from Accounts." to "حُفظ هذا الحساب ببيانات مختلفة. افتحه من الحسابات.",
            "Use cash or debit with an asset account, and credit with a liability." to "اربط النقد أو الخصم بحساب أصول، والائتمان بحساب التزام.",
            "Use only the last four card digits." to "اكتب آخر أربعة أرقام للبطاقة فقط.",
            "Use short nicknames, without card numbers, PINs or passwords." to "استخدم أسماء مختصرة، دون أرقام بطاقات أو رموز سرية أو كلمات مرور.",
            "Restore the account before editing its payment methods." to "استعد الحساب قبل تعديل طرق الدفع الخاصة به.",
            "A statement reference or reason is required" to "اكتب مرجع كشف الحساب أو سبب المطابقة.",
            "Use a name from 1 to 80 characters." to "استخدم اسماً من حرف إلى ٨٠ حرفاً.",
            "Allocate between zero and the target amount." to "خصص مبلغاً من صفر حتى المبلغ المستهدف.",
            "Enter a recurring expense name." to "اكتب اسماً للمصروف المتكرر.",
            "Enter an amount greater than zero." to "اكتب مبلغاً أكبر من صفر.",
            "Enter a repeat interval from 1 to 365." to "اكتب فترة تكرار من ١ إلى ٣٦٥.",
            "Enter a valid time in HH:mm format." to "اكتب وقتاً صحيحاً بصيغة ساعة:دقيقة.",
            "Enter reminder days from 0 to 90." to "اكتب مهلة تنبيه من ٠ إلى ٩٠ يوماً.",
            "Enter a merchant or note." to "اكتب اسم التاجر أو ملاحظة.",
            "Choose today or an earlier date." to "اختر تاريخ اليوم أو تاريخاً سابقاً.",
            "Enter a valid date in YYYY-MM-DD format." to "أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم.",
            "Enter a correction reason, up to 500 characters." to "اكتب سبب التصحيح، حتى ٥٠٠ حرف.",
            "Choose an active category" to "اختر فئة نشطة.",
            "Your records changed while the backup was being checked. Nothing was replaced. Retry restore." to "تغيرت بياناتك أثناء التحقق من النسخة. لم تُستبدل أي بيانات. أعد محاولة الاستعادة.",
            "Use an exact amount with at most two decimal places" to "استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر.",
            "Choose your personal image again." to "اختر صورتك الشخصية مجدداً.",
            "Check the details and try again." to "تحقق من البيانات وحاول مجدداً.",
            "This amount exceeds the supported range. Use a smaller amount." to "المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر.",
            "Choose an account" to "اختر حساباً.",
            "Transaction no longer exists" to "لم تعد المعاملة موجودة. ارجع إلى السجل وراجعه مجدداً.",
            "This record needs its original correction workflow" to "استخدم طريقة التصحيح الأصلية لهذا القيد.",
            "Use split correction to retain all categories" to "استخدم تصحيح المصروف المقسم للاحتفاظ بكل الفئات.",
            "Pause recurring expenses before archiving their category" to "أوقف المصروفات المتكررة مؤقتاً قبل أرشفة فئتها.",
            "This record has already been reversed" to "عُكس هذا القيد بالفعل. راجع السجل قبل المحاولة مجدداً.",
            "Correct the actual installment allocation before reversing this payment" to "صحح تخصيص سداد القسط الفعلي قبل عكس هذه الدفعة.",
            "Pause recurring expenses before archiving their account" to "أوقف المصروفات المتكررة مؤقتاً قبل أرشفة حسابها.",
            "The selected record changed. Review it again." to "تغير القيد المحدد. راجعه مجدداً.",
            "A similar payment already exists. Link it or confirm this was a separate payment." to "توجد دفعة مشابهة بالفعل. اربطها أو أكد أنها دفعة مستقلة.",
            "SMS read permission is required" to "اسمح بقراءة الرسائل النصية قبل استيرادها.",
            "Finish processing before editing the transcript" to "انتظر انتهاء المعالجة قبل تعديل النص.",
            "A voided payment identity cannot be reused" to "لا يمكن إعادة استخدام دفعة أُلغي تسجيلها. راجع القسط وسجل دفعة جديدة.",
            "Choose an unreversed expense with this exact payment amount and date" to "اختر مصروفاً لم يُعكس، بنفس مبلغ الدفعة وتاريخها تماماً.",
            "This bank record is already matched to an installment" to "رُبط هذا القيد البنكي بقسط بالفعل. راجع القسط المرتبط.",
            "A similar payment exists. Match it or confirm a separate payment." to "توجد دفعة مشابهة. طابقها أو أكد أنها دفعة مستقلة.",
            "Original payment journals are missing" to "قيود الدفعة الأصلية غير متاحة. راجع القسط قبل المحاولة مجدداً.",
            "Create a separate budget to change its currency or scope" to "أنشئ ميزانية منفصلة لتغيير العملة أو نطاق الحساب والفئة.",
            "Review savings allocations before restoring this goal" to "راجع تخصيصات الادخار قبل استعادة هذا الهدف.",
            "This account does not have enough unallocated savings" to "لا يحتوي هذا الحساب على مدخرات غير مخصصة تكفي لهذا المبلغ.",
            "Category parents cannot form a cycle" to "اختر فئة رئيسية لا تكون فرعاً من هذه الفئة.",
            "Parent category does not exist" to "الفئة الرئيسية غير موجودة. اختر فئة أخرى.",
            "Use up to 20 tags per transaction" to "استخدم حتى ٢٠ وسماً لكل معاملة.",
            "Tags need 1–40 visible characters" to "اكتب لكل وسم من حرف ظاهر إلى ٤٠ حرفاً ظاهراً.",
            "No unfinished backup remains. Start a new backup explicitly." to "لم تعد هناك نسخة غير مكتملة. اختر بدء نسخة جديدة.",
            "An unfinished backup needs review before it can resume" to "راجع النسخة غير المكتملة قبل استكمالها.",
            "Unfinished backup no longer matches this wallet or audio choice" to "لم تعد النسخة غير المكتملة تطابق هذه المحفظة أو خيار الصوت. راجعها وابدأ نسخة جديدة.",
            "Drive upload interrupted. Retry when connected." to "توقف رفع النسخة إلى Drive. تحقق من الاتصال وحاول مجدداً.",
            "Drive upload made no progress" to "لم يتقدم رفع النسخة إلى Drive. تحقق من الاتصال وحاول مجدداً.",
            "Unfinished backup data is missing or damaged" to "بيانات النسخة غير المكتملة مفقودة أو تالفة. ابدأ نسخة جديدة.",
            "Unfinished backup changed" to "تغيرت النسخة غير المكتملة. راجعها مجدداً.",
            "Unfinished backup could not be cleared" to "تعذر حذف النسخة غير المكتملة. حاول مجدداً قبل بدء نسخة جديدة.",
            "Backup staging cleanup could not finish" to "تعذر تنظيف ملفات النسخ المؤقتة. تحقق من المساحة وحاول مجدداً.",
            "Stop recording and processing before backing up original audio" to "أوقف التسجيل والمعالجة قبل نسخ الصوت الأصلي.",
            "Ledger metadata exceeds the supported backup size" to "بيانات السجل تتجاوز حجم النسخ المتاح. راجع البيانات قبل المحاولة مجدداً.",
            "Audio manifest exceeds the supported backup size" to "بيانات الصوت تتجاوز حجم النسخ المتاح. جرّب نسخة دون الصوت الأصلي.",
            "Stop audio capture and processing before restoring" to "أوقف تسجيل الصوت ومعالجته قبل الاستعادة.",
            "Finish processing before removing original audio" to "انتظر انتهاء المعالجة قبل إزالة الصوت الأصلي.",
            "Audio file could not be removed" to "تعذر إزالة ملف الصوت. حاول مجدداً.",
            "Enter a whole number of periods." to "اكتب عدداً صحيحاً للفترات.",
            "Check the backup time, interval and day." to "تحقق من وقت النسخ والتكرار واليوم.",
            "Use at least 12 characters for the recovery secret" to "استخدم ١٢ حرفاً على الأقل لسر الاستعادة.",
            "The uploaded backup could not be verified. Retry the backup." to "تعذر التحقق من النسخة المرفوعة. أعد محاولة النسخ.",
            "This backup is incomplete or damaged. Choose another backup." to "هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى.",
            "This backup exceeds the supported size. Use a smaller backup." to "حجم هذه النسخة يتجاوز الحد المتاح. استخدم نسخة أصغر.",
            "The saved audio could not be opened. Try another recording." to "تعذر فتح الصوت المحفوظ. جرّب تسجيلاً آخر."
        )
        for((english,arabic)in messages)for(raw in listOf(english,arabic)) {
            assertEquals("English guidance for $raw",english,operationFailureMessage(raw,false))
            assertEquals("Arabic guidance for $raw",arabic,operationFailureMessage(raw,true))
            for(language in listOf(false,true)) {
                val expected=if(language)"تحقق من البيانات وحاول مجدداً."else"Check the details and try again."
                assertEquals(expected,operationFailureMessage(raw+" PRIVATE_SYNTHETIC",language))
            }
        }
    }
    @Test fun knownTechnicalAliasesUseOnlySafeLocalizedGuidance() {
        val aliases=listOf(
            Triple("Personal icon is missing","Choose your personal image again.","اختر صورتك الشخصية مجدداً."),
            Triple("Personal icon must be a PNG","Choose a PNG, WebP or JPEG image","اختر صورة بصيغة PNG أو WebP أو JPEG."),
            Triple("Invalid personal icon dimensions","Choose your personal image again.","اختر صورتك الشخصية مجدداً."),
            Triple("long overflow","This amount exceeds the supported range. Use a smaller amount.","المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر."),
            Triple("BigInteger out of long range","This amount exceeds the supported range. Use a smaller amount.","المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر."),
            Triple("Balance exceeds supported integer range","This amount exceeds the supported range. Use a smaller amount.","المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر."),
            Triple("Overflow","This amount exceeds the supported range. Use a smaller amount.","المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر."),
            Triple("Uploaded backup verification failed","The uploaded backup could not be verified. Retry the backup.","تعذر التحقق من النسخة المرفوعة. أعد محاولة النسخ."),
            Triple("Unexpected upload status","Drive upload interrupted. Retry when connected.","توقف رفع النسخة إلى Drive. تحقق من الاتصال وحاول مجدداً."),
            Triple("Invalid upload acknowledgement","Drive upload interrupted. Retry when connected.","توقف رفع النسخة إلى Drive. تحقق من الاتصال وحاول مجدداً."),
            Triple("Unexpected Drive upload endpoint","Drive upload interrupted. Retry when connected.","توقف رفع النسخة إلى Drive. تحقق من الاتصال وحاول مجدداً."),
            Triple("Backup references missing exchange rates","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Backup references a missing personal icon","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Device-specific audio paths are not a portable backup","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Invalid or duplicate backup entry","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Invalid original-audio timeline","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Invalid backup envelope","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Invalid streaming backup","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Invalid backup frame","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Trailing backup data","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Original audio has a missing or duplicate window","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Invalid original audio window","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Processed audio is out of order","This backup is incomplete or damaged. Choose another backup.","هذه النسخة غير مكتملة أو تالفة. اختر نسخة أخرى."),
            Triple("Backup exceeds limit","This backup exceeds the supported size. Use a smaller backup.","حجم هذه النسخة يتجاوز الحد المتاح. استخدم نسخة أصغر."),
            Triple("Backup exceeds 4 GB","This backup exceeds the supported size. Use a smaller backup.","حجم هذه النسخة يتجاوز الحد المتاح. استخدم نسخة أصغر."),
            Triple("Invalid audio path","The saved audio could not be opened. Try another recording.","تعذر فتح الصوت المحفوظ. جرّب تسجيلاً آخر."),
            Triple("Invalid saved audio path","The saved audio could not be opened. Try another recording.","تعذر فتح الصوت المحفوظ. جرّب تسجيلاً آخر."),
            Triple("Invalid audio window","The saved audio could not be opened. Try another recording.","تعذر فتح الصوت المحفوظ. جرّب تسجيلاً آخر.")
        )
        for((raw,english,arabic)in aliases) {
            assertEquals(english,operationFailureMessage(raw,false))
            assertEquals(arabic,operationFailureMessage(raw,true))
        }
    }
    @Test fun absentAndGenericOperationFailuresHaveSafeLocalizedGuidance() {
        for(raw in listOf(null,"","   ","Failed requirement.","Check failed.")) {
            assertEquals("Check the details and try again.",operationFailureMessage(raw,false))
            assertEquals("تحقق من البيانات وحاول مجدداً.",operationFailureMessage(raw,true))
        }
    }
    @Test fun unknownOperationFailuresNeverExposeInputOrImplementationDetails() {
        val privateValue="PRIVATE_SYNTHETIC_FINANCIAL_INPUT"
        val diagnostics=listOf(
            "Text '$privateValue' could not be parsed at index 0",
            "For input string: \"$privateValue\"",
            "No enum constant com.saldovault.core.Currency.$privateValue",
            "SQLiteException /private/$privateValue",
            "JSONObject[\"$privateValue\"] not found.",
            "Choose an account $privateValue",
            "Remote request failed (503) $privateValue",
            privateValue
        )
        for(raw in diagnostics)for(arabic in listOf(false,true)) {
            val expected=if(arabic)"تحقق من البيانات وحاول مجدداً."else"Check the details and try again."
            val actual=operationFailureMessage(raw,arabic)
            assertEquals(expected,actual)
            assertFalse(actual.contains(privateValue))
            assertFalse(actual.contains("com.saldovault"))
            assertFalse(actual.contains("/private"))
        }
    }
    @Test fun storedArabicValidationFollowsTheCurrentLanguage() {
        val english="Use an account name from 1 to 80 characters."
        val arabic="استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً."
        assertEquals(english,operationFailureMessage(arabic,false))
        assertEquals(arabic,operationFailureMessage(arabic,true))
    }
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
            "End date must be on or after the first date." to "يجب أن يكون تاريخ الانتهاء في أول تاريخ أو بعده.",
            "Enter a whole occurrence count greater than zero." to "اكتب عدداً صحيحاً للاستحقاقات أكبر من صفر.",
            "Choose at least one weekday." to "اختر يوماً واحداً على الأقل من أيام الأسبوع.",
            "Use non-negative principal, interest and fees." to "استخدم أصلاً وفائدة ورسوماً غير سالبة.",
            "Enter a total payment greater than zero." to "اكتب إجمالي سداد أكبر من صفر.",
            "Principal cannot exceed the remaining installment." to "لا يمكن أن يتجاوز الأصل المتبقي من القسط.",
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
