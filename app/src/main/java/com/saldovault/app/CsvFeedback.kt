package com.saldovault.app

import com.saldovault.core.TransactionCsv

/** Only app-owned CSV diagnostics are shown; parser exceptions can contain imported text. */
internal fun csvImportFeedback(raw:String?,arabic:Boolean):String {
    fun text(en:String,ar:String)=if(arabic)ar else en
    val translated=when(raw) {
        "CSV exceeds 8 MB"->"حجم ملف CSV يتجاوز ٨ ميجابايت."
        "Expected seven columns"->"يجب أن يحتوي الصف على سبعة أعمدة."
        "Future date needs a recurring plan"->"استخدم خطة متكررة للمعاملات ذات التاريخ المستقبلي."
        "Type must be EXPENSE, INCOME or REFUND"->"يجب أن يكون النوع EXPENSE أو INCOME أو REFUND."
        "Use an exact amount with at most two decimal places"->"استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر."
        "Amount must be positive"->"يجب أن يكون المبلغ أكبر من الصفر."
        "Account must match one active account in this currency"->"يجب أن يطابق الحساب حساباً نشطاً واحداً بهذه العملة."
        "Category must match one existing category"->"يجب أن تطابق الفئة فئة موجودة واحدة."
        "Choose an active category"->"اختر فئة نشطة."
        "The import preview changed. Reopen the file and review it again."->"تغيّرت معاينة الاستيراد. افتح الملف وراجعه مجدداً."
        "Note exceeds 2,000 characters"->"الملاحظة تتجاوز ٢٠٠٠ حرف."
        "CSV exceeds 10,000 rows"->"ملف CSV يتجاوز ١٠٠٠٠ صف."
        "Unexpected quote in CSV"->"علامة اقتباس في غير موضعها في ملف CSV."
        "Use LF or CRLF line endings"->"استخدم نهايات أسطر LF أو CRLF في ملف CSV."
        "Unexpected text after a quoted field"->"يوجد نص غير متوقع بعد حقل محاط بعلامتي اقتباس."
        "Unclosed quoted CSV field"->"يوجد حقل في ملف CSV بعلامة اقتباس غير مغلقة."
        "Fix every row error before importing"->"صحح كل أخطاء الصفوف قبل الاستيراد."
        "No transactions to import"->"لا توجد معاملات للاستيراد."
        else->null
    }
    if(translated!=null)return if(arabic)translated else requireNotNull(raw)
    val header="Use columns: "+TransactionCsv.columns.joinToString(", ")
    if(raw==header)return text(header,"استخدم الأعمدة: "+TransactionCsv.columns.joinToString(", "))
    Regex("Row (\\d+) resembles an existing payment\\. Review it before choosing separate payments\\.").matchEntire(raw.orEmpty())?.let {
        return text(requireNotNull(raw),"الصف ${it.groupValues[1]} يشبه معاملة مسجلة. راجعه قبل تأكيد أنها دفعة مستقلة.")
    }
    return when {
        raw?.startsWith("No enum constant com.saldovault.core.EntryKind.")==true->csvImportFeedback("Type must be EXPENSE, INCOME or REFUND",arabic)
        raw?.startsWith("No enum constant com.saldovault.core.Currency.")==true->text("Use EGP, EUR or USD for currency.","استخدم EGP أو EUR أو USD للعملة.")
        raw?.startsWith("Text '")==true&&raw.contains("could not be parsed")->text("Use dates in YYYY-MM-DD format.","استخدم التاريخ بصيغة YYYY-MM-DD.")
        raw=="Overflow"->text("The amount is too large. Use a smaller amount.","المبلغ أكبر من الحد المتاح. استخدم مبلغاً أصغر.")
        else->text("Check the CSV columns and row values, then try again.","تحقق من أعمدة CSV وقيم الصفوف ثم حاول مجدداً.")
    }
}

internal fun csvImportSuccess(count:Int,arabic:Boolean):String=if(arabic)
    "المعاملات المستوردة: $count. تم تخطي الصفوف المستوردة سابقاً."
else "Transactions imported: $count. Previously imported rows were skipped."
