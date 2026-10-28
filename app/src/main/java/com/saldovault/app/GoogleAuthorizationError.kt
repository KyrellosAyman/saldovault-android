package com.saldovault.app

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

internal fun operationFailureMessage(raw:String?,arabic:Boolean):String = when {
    arabic&&raw=="Statement date cannot be in the future."->"لا يمكن أن يكون تاريخ الكشف في المستقبل."
    arabic&&raw=="Due date must be after the statement date."->"يجب أن يكون تاريخ الاستحقاق بعد تاريخ الكشف."
    arabic&&raw=="Use a non-negative statement balance and a minimum no greater than that balance."->"أدخل رصيد كشف غير سالب وحداً أدنى لا يتجاوز هذا الرصيد."
    arabic&&raw=="Repayment details changed. Cancel and review the allocation again."->"تغيرت بيانات السداد. ألغِ العملية وراجع التخصيص مجدداً."
    arabic&&raw=="Choose a confirmed card repayment"->"اختر سداداً مؤكداً للبطاقة."
    arabic&&raw=="This payment is already allocated"->"خُصص هذا السداد بالفعل. اختر سداداً آخر."
    arabic&&raw=="Undo excess statement allocations before reducing this balance"->"ألغِ التخصيصات الزائدة قبل تخفيض رصيد الكشف."
    raw=="Personal icon is missing"->trDeviceMessage(arabic,"Choose your personal image again.","اختر صورتك الشخصية مجدداً.")
    raw=="Category identity conflicts with existing data"->trDeviceMessage(arabic,"This category conflicts with existing data. No changes were saved.","تتعارض هذه الفئة مع بيانات موجودة. لم تُحفظ أي تغييرات.")
    raw=="Document identity conflicts with existing data"->trDeviceMessage(arabic,"This item conflicts with existing data. No changes were saved.","يتعارض هذا العنصر مع بيانات موجودة. لم تُحفظ أي تغييرات.")
    arabic&&raw=="Category parents cannot form a cycle"->"اختر فئة رئيسية خارج الفئات الفرعية لهذه الفئة."
    arabic&&raw=="Parent category does not exist"->"اختر فئة رئيسية موجودة أو اختر بدون."
    raw=="Use an exact amount with at most two decimal places"->csvImportFeedback(raw,arabic)
    raw.isNullOrBlank()||raw=="Failed requirement."->trDeviceMessage(arabic,"Check the details and try again.","تحقق من البيانات وحاول مجدداً.")
    raw in listOf("long overflow","BigInteger out of long range","Balance exceeds supported integer range")->trDeviceMessage(arabic,"This amount exceeds the supported range. Use a smaller amount.","المبلغ يتجاوز الحد المتاح. استخدم مبلغاً أصغر.")
    arabic&&raw=="Enter an English name of 1 to 60 characters."->"اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً."
    arabic&&raw=="Enter an Arabic name of 1 to 60 characters."->"اكتب اسماً بالعربية من حرف إلى ٦٠ حرفاً."
    arabic&&raw=="Use an account name from 1 to 80 characters."->"استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً."
    arabic&&raw=="Enter a colour as #RRGGBB, for example #D9B76A."->"اكتب لوناً بصيغة \u2066#RRGGBB\u2069، مثل \u2066#D9B76A\u2069."
    arabic&&raw=="A category with this name already exists"->"توجد فئة بهذا الاسم بالفعل. اختر اسماً آخر."
    arabic&&raw=="Choose an image smaller than 4 MB"->"اختر صورة أصغر من ٤ ميجابايت."
    arabic&&raw=="Choose a PNG, WebP or JPEG image"->"اختر صورة بصيغة PNG أو WebP أو JPEG."
    arabic&&raw=="Image could not be decoded"->"تعذر قراءة الصورة. اختر صورة أخرى."
    arabic&&raw=="This account was already saved with different details. Open it from Accounts."->"حُفظ هذا الحساب ببيانات مختلفة. افتحه من الحسابات."
    arabic&&raw=="Use cash or debit with an asset account, and credit with a liability."->"اربط النقد أو الخصم بحساب أصول، والائتمان بحساب التزام."
    arabic&&raw=="Use only the last four card digits."->"اكتب آخر أربعة أرقام للبطاقة فقط."
    arabic&&raw=="Use short nicknames, without card numbers, PINs or passwords."->"استخدم أسماء مختصرة، دون أرقام بطاقات أو رموز سرية أو كلمات مرور."
    arabic&&raw=="Restore the account before editing its payment methods."->"استعد الحساب قبل تعديل طرق الدفع الخاصة به."
    arabic&&raw=="A statement reference or reason is required"->"اكتب مرجع كشف الحساب أو سبب المطابقة."
    arabic&&raw=="Use a name from 1 to 80 characters."->"استخدم اسماً من حرف إلى ٨٠ حرفاً."
    arabic&&raw=="Allocate between zero and the target amount."->"خصص مبلغاً من صفر حتى المبلغ المستهدف."
    arabic&&raw=="Enter a recurring expense name."->"اكتب اسماً للمصروف المتكرر."
    arabic&&raw=="Enter an amount greater than zero."->"اكتب مبلغاً أكبر من صفر."
    arabic&&raw=="Enter a repeat interval from 1 to 365."->"اكتب فترة تكرار من ١ إلى ٣٦٥."
    arabic&&raw=="Enter a valid time in HH:mm format."->"اكتب وقتاً صحيحاً بصيغة ساعة:دقيقة."
    arabic&&raw=="Enter reminder days from 0 to 90."->"اكتب مهلة تنبيه من ٠ إلى ٩٠ يوماً."
    arabic&&raw=="Enter a merchant or note."->"اكتب اسم التاجر أو ملاحظة."
    arabic&&raw=="Choose today or an earlier date."->"اختر تاريخ اليوم أو تاريخاً سابقاً."
    arabic&&raw=="Enter a valid date in YYYY-MM-DD format."->"أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم."
    arabic&&raw=="Enter a correction reason, up to 500 characters."->"اكتب سبب التصحيح، حتى ٥٠٠ حرف."
    arabic&&raw=="Choose an active category"->"اختر فئة نشطة."
    arabic&&raw=="Your records changed while the backup was being checked. Nothing was replaced. Retry restore."->"تغيرت بياناتك أثناء التحقق من النسخة. لم تُستبدل أي بيانات. أعد محاولة الاستعادة."
    else->raw
}
