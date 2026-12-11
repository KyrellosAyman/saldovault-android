package com.saldovault.app

import com.saldovault.app.integration.BackupPrivacyChanged
import com.saldovault.app.integration.DriveAccountChanged
import com.saldovault.app.integration.RemoteFailure
import com.saldovault.app.integration.driveAccountChangedMessage

internal fun driveConnectFailureMessage(error:Exception,arabic:Boolean):String=when(error) {
    is DriveAccountChanged->driveAccountChangedMessage(arabic)
    is BackupPrivacyChanged->trDeviceMessage(arabic,"Backup options changed. Try signing in again.","تغيرت خيارات النسخ. حاول تسجيل الدخول مجدداً.")
    is RemoteFailure->when(error.status) {
        401->trDeviceMessage(arabic,"Google authorization expired. Tap Sign in to Google Drive again.","انتهى تفويض جوجل. اضغط تسجيل الدخول إلى Google Drive مجدداً.")
        403->trDeviceMessage(arabic,"Google refused access to Drive (code 403). You can still export or restore a file below.","رفضت جوجل الوصول إلى Drive (رمز 403). لا يزال بإمكانك تصدير ملف أو استعادته أدناه.")
        else->trDeviceMessage(arabic,"Drive could not finish linking (code ${error.status}). Try again or use a file backup.","تعذر إكمال الربط مع Drive (رمز ${error.status}). حاول مجدداً أو استخدم نسخة ملف.")
    }
    else->trDeviceMessage(arabic,"Drive could not finish linking. Check your connection or use a file backup.","تعذر إكمال الربط مع Drive. تحقق من الاتصال أو استخدم نسخة ملف.")
}

/** Numeric Google status only; never surface tokens, account data or raw exception bodies. */
internal fun googleAuthorizationMessage(code:Int?,cancelled:Boolean,arabic:Boolean):String {
    fun text(en:String,ar:String)=if(arabic)ar else en
    if(cancelled||code==16||code==12501)return text("Google connection cancelled. Try Connect again when ready.","أُلغي الاتصال بجوجل. اضغط ربط عندما تكون مستعداً.")
    return when(code) {
        10->text("Google Drive setup is incomplete (code 10). Please contact support.","إعداد Google Drive غير مكتمل (رمز 10). تواصل مع الدعم.")
        7,15,22->text("Google could not connect${code?.let { " (code $it)" }.orEmpty()}. Check your connection and try again.","تعذر الاتصال بجوجل (رمز $code). تحقق من الإنترنت وحاول مجدداً.")
        4,5->text("Choose a Google account on this phone, then try Connect again (code $code).","اختر حساب جوجل على الهاتف ثم حاول الربط مجدداً (رمز $code).")
        2,3,17->text("Google Play services is unavailable (code $code). Enable or update it, then try again.","خدمات Google Play غير متاحة (رمز $code). فعّلها أو حدّثها ثم حاول مجدداً.")
        else->text("Google connection failed${code?.let { " (code $it)" }.orEmpty()}. Retry; if it continues, send this code to the developer.","تعذر ربط جوجل${code?.let { " (رمز $it)" }.orEmpty()}. حاول مجدداً، وأرسل الرمز للمطور إذا تكرر الخطأ.")
    }
}
internal fun recoverySecretError(secret:String,arabic:Boolean):String? = if(secret.length>=12)null else if(arabic)"اكتب سر استعادة من ١٢ حرفاً على الأقل."else"Enter a recovery secret of at least 12 characters."

/** Only exact app-owned messages may reach the UI; unknown exceptions can contain financial input. */
private val operationFailureTranslations=listOf(
    "Enter gold weight in grams." to "أدخل وزن الذهب بالجرام.",
    "This holding is referenced by another record." to "هذا الأصل مرتبط بقيد آخر.",
    "Choose a private SaldoVault folder in your Google Drive." to "اختر مجلد SaldoVault خاصاً في Google Drive.",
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
    "Undo the reimbursement link before correcting this record." to "ألغِ ربط المبلغ المستحق قبل تصحيح هذا القيد.",
    "Undo repayment links before undoing this claim." to "ألغِ روابط المبالغ المحصّلة قبل إلغاء هذا المستحق.",
    "This transaction already has a reimbursement link." to "هذه المعاملة مرتبطة بالفعل بمبلغ مستحق.",
    "Repayment exceeds the outstanding amount." to "المبلغ المحصّل يتجاوز المبلغ المتبقي.",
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
    "End date must be on or after the first date." to "يجب أن يكون تاريخ الانتهاء في أول تاريخ أو بعده.",
    "Enter a whole occurrence count greater than zero." to "اكتب عدداً صحيحاً للاستحقاقات أكبر من صفر.",
    "Choose at least one weekday." to "اختر يوماً واحداً على الأقل من أيام الأسبوع.",
    "Use non-negative principal, interest and fees." to "استخدم أصلاً وفائدة ورسوماً غير سالبة.",
    "Enter a total payment greater than zero." to "اكتب إجمالي سداد أكبر من صفر.",
    "Principal cannot exceed the remaining installment." to "لا يمكن أن يتجاوز الأصل المتبقي من القسط.",
    "Enter a merchant or note." to "اكتب اسم التاجر أو ملاحظة.",
    "Choose today or an earlier date." to "اختر تاريخ اليوم أو تاريخاً سابقاً.",
    "Enter a valid date in YYYY-MM-DD format." to "أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم.",
    "Enter a correction reason, up to 500 characters." to "اكتب سبب التصحيح، حتى ٥٠٠ حرف.",
    "Choose an active category" to "اختر فئة نشطة.",
    "Your records changed while the backup was being checked. Nothing was replaced. Retry restore." to "تغيرت بياناتك أثناء التحقق من النسخة. لم تُستبدل أي بيانات. أعد محاولة الاستعادة.",
    "Use an exact amount with at most two decimal places" to "استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر.",
    "This category conflicts with existing data. No changes were saved." to "تتعارض هذه الفئة مع بيانات موجودة. لم تُحفظ أي تغييرات.",
    "This item conflicts with existing data. No changes were saved." to "يتعارض هذا العنصر مع بيانات موجودة. لم تُحفظ أي تغييرات.",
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
    "The saved audio could not be opened. Try another recording." to "تعذر فتح الصوت المحفوظ. جرّب تسجيلاً آخر.",
    "This entry was already handled. Review the current list." to "تمت معالجة هذه المعاملة بالفعل. راجع القائمة الحالية.",
    "This draft changed. Review the current details again." to "تغيرت المسودة. راجع التفاصيل الحالية مرة أخرى.",
    "Finish the recording before reviewing this entry." to "أنهِ التسجيل قبل مراجعة هذه المعاملة.",
    "Original source is unavailable." to "المصدر الأصلي غير متاح.",
    "Choose an account type." to "اختر نوع الحساب.",
    "Choose the actual currency." to "اختر العملة الفعلية.",
    "A matching account already exists. Select it or restore it from Accounts." to "يوجد حساب مطابق بالفعل. اختره أو استعده من الحسابات.",
    "Choose the existing account. Its opening balance is already recorded." to "اختر الحساب الموجود. رصيده الافتتاحي مسجل بالفعل.",
    "Enter a category name." to "أدخل اسم الفئة.",
    "A matching category already exists. Select it or restore it from Categories." to "توجد فئة مطابقة بالفعل. اخترها أو استعدها من الفئات.",
    "This category was already saved. Review the current choices." to "تم حفظ الفئة بالفعل. راجع الاختيارات الحالية.",
    "Review the spoken currency before using a different account currency." to "راجع العملة المذكورة قبل استخدام عملة حساب مختلفة.",
    "Review the unsupported spoken currency before confirming." to "راجع العملة المذكورة غير المدعومة قبل التأكيد."
)

internal fun operationFailureMessage(raw:String?,arabic:Boolean):String {
    val known=when(raw) {
        "Category identity conflicts with existing data"->"This category conflicts with existing data. No changes were saved."
        "Document identity conflicts with existing data"->"This item conflicts with existing data. No changes were saved."
        "Personal icon is missing","Invalid personal icon dimensions"->"Choose your personal image again."
        "Personal icon must be a PNG"->"Choose a PNG, WebP or JPEG image"
        "long overflow","BigInteger out of long range","Balance exceeds supported integer range","Overflow"->"This amount exceeds the supported range. Use a smaller amount."
        "Uploaded backup verification failed"->"The uploaded backup could not be verified. Retry the backup."
        "Unexpected upload status","Invalid upload acknowledgement","Unexpected Drive upload endpoint"->"Drive upload interrupted. Retry when connected."
        "Backup references missing exchange rates","Backup references a missing personal icon","Device-specific audio paths are not a portable backup","Invalid or duplicate backup entry","Invalid original-audio timeline","Invalid backup envelope","Invalid streaming backup","Invalid backup frame","Trailing backup data","Original audio has a missing or duplicate window","Invalid original audio window","Processed audio is out of order"->"This backup is incomplete or damaged. Choose another backup."
        "Backup exceeds limit","Backup exceeds 4 GB"->"This backup exceeds the supported size. Use a smaller backup."
        "Invalid audio path","Invalid saved audio path","Invalid audio window"->"The saved audio could not be opened. Try another recording."
        else->raw
    }
    val translated=operationFailureTranslations.firstOrNull { known==it.first||known==it.second }
    return translated?.let { if(arabic)it.second else it.first }
        ?:trDeviceMessage(arabic,"Check the details and try again.","تحقق من البيانات وحاول مجدداً.")
}
