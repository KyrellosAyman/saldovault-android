package com.saldovault.app

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import com.saldovault.app.data.*
import com.saldovault.core.Currency
import com.saldovault.core.EntryKind
import com.saldovault.core.JournalEntry
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable internal fun LedgerSettings(s:VaultState,model:VaultModel,open:(String)->Unit) {
    SectionLabel(tr("Accounts","الحسابات"))
    MenuRow(tr("Account groups","مجموعات الحسابات"),modifier=Modifier.testTag("settings-account-groups"),icon=R.drawable.lc_wallet){open("accountGroups")}
    MenuRow(tr("Manage accounts","إدارة الحسابات"),modifier=Modifier.testTag("settings-manage-accounts")){open("manageAccounts")}
    MenuRow(tr("Archived groups","المجموعات المؤرشفة")){open("archivedGroups")}
    MenuRow(tr("Archived accounts","الحسابات المؤرشفة")){open("archivedAccounts")}
    SurfaceCard {
        SettingToggle(tr("Show transfers in records","عرض التحويلات في المعاملات"),tr("Transfer principal is never income or spending; recorded fees still count.","أصل التحويل لا يُحسب دخلاً أو مصروفاً؛ الرسوم المسجلة تحتسب."),s.enabled("showTransfers",true)){model.setting("showTransfers",it.toString())}
        HorizontalDivider()
        Text(tr("Card expense timing","توقيت مصروفات البطاقة"),style=MaterialTheme.typography.titleSmall)
        Caption(tr("Purchases count on the transaction date. Statement repayment is a transfer, not spending again. View due balances in Accounts.","تُحسب المشتريات بتاريخ المعاملة. سداد الكشف تحويل وليس مصروفاً جديداً. راجع المبالغ المستحقة في الحسابات."))
        TextButton(onClick={open("manageAccounts")}){Text(tr("Manage card statements","إدارة كشوف البطاقات"))}
    }
    SectionLabel(tr("Categories & planning","الفئات والتخطيط"))
    MenuRow(tr("Income categories","فئات الدخل"),modifier=Modifier.testTag("settings-income-categories")){open("incomeCategories")}
    MenuRow(tr("Expense categories & subcategories","فئات المصروفات والفئات الفرعية")){open("categories")}
    SurfaceCard {
        SettingToggle(tr("Subcategories in new entries","الفئات الفرعية في المعاملات الجديدة"),tr("Turning off hides child choices; existing records stay unchanged.","الإيقاف يخفي الاختيارات الفرعية؛ لا تتغير السجلات السابقة."),s.enabled("subcategories",true)){model.setting("subcategories",it.toString())}
    }
    MenuRow(tr("Budgets","الميزانيات")){open("budgets")}
    MenuRow(tr("Recurring entries","المعاملات المتكررة")){open("bills")}
    SectionLabel(tr("Ledger preferences","تفضيلات السجل"))
    val locale=Locale.forLanguageTag(if(LocalArabic.current)"ar"else"en")
    Choice(tr("Weekly start day","بداية الأسبوع"),s.weekStart().name,DayOfWeek.entries.map { it.name to it.getDisplayName(TextStyle.FULL,locale) }){model.setting("weekStart",it)}
    Choice(tr("Monthly start date","بداية الشهر المالي"),s.monthStart().toString(),(1..31).map { it.toString() to it.toString() }){model.setting("monthStart",it)}
    Caption(tr("Short months use their last day. Calendar always shows actual calendar dates.","تستخدم الشهور القصيرة آخر يوم فيها. يعرض التقويم التواريخ الفعلية دائماً."))
    Choice(tr("Secondary currency","العملة الثانوية"),s.setting("secondaryCurrency",""),listOf("" to tr("Off","إيقاف"))+Currency.entries.filter { it.name!=s.setting("currency","EGP") }.map { it.name to it.name }){model.setting("secondaryCurrency",it)}
    Choice(tr("Start screen","شاشة البداية"),s.setting("startScreen","home"),listOf("home" to tr("Home dashboard","الرئيسية"),"daily" to tr("Daily records","المعاملات اليومية"),"calendar" to tr("Calendar","التقويم"))){model.setting("startScreen",it)}
    Choice(tr("Income & expense colors","ألوان الدخل والمصروفات"),s.setting("flowColors","standard"),listOf("standard" to tr("SaldoVault colors","ألوان SaldoVault"),"neutral" to tr("Neutral","محايدة"))){model.setting("flowColors",it)}
    Choice(tr("Time input","إدخال الوقت"),s.setting("entryTime","automatic"),listOf("automatic" to tr("Automatic","تلقائي"),"manual" to tr("Enter time","إدخال الوقت"))){model.setting("entryTime",it)}
    SurfaceCard {
        SettingToggle(tr("Carry over prior net flow","ترحيل صافي التدفق السابق"),tr("Shows cumulative income less expenses before the selected period, not bank balances.","يعرض صافي الدخل ناقص المصروفات قبل الفترة وليس أرصدة البنوك."),s.enabled("carryOver")){model.setting("carryOver",it.toString())}
        HorizontalDivider()
        SettingToggle(tr("Quick add","إضافة سريعة"),tr("Keep optional fields collapsed when adding an entry.","إخفاء الحقول الاختيارية عند إضافة معاملة."),s.enabled("quickAdd",true)){model.setting("quickAdd",it.toString())}
        HorizontalDivider()
        SettingToggle(tr("Show descriptions","عرض الوصف"),checked=s.enabled("showDescription",true)){model.setting("showDescription",it.toString())}
        HorizontalDivider()
        SettingToggle(tr("Autocomplete descriptions","إكمال الوصف تلقائياً"),tr("Suggestions are from your own saved entries, on-device.","الاقتراحات من معاملاتك المحفوظة على الجهاز."),s.enabled("autocomplete",true)){model.setting("autocomplete",it.toString())}
    }
}

internal fun entryCategoryLabel(s:VaultState,e:JournalEntry,ar:Boolean):String {
    if(e.kind==EntryKind.TRANSFER)return trDeviceMessage(ar,"Transfer","تحويل")
    val income=e.postings.firstOrNull { p->s.accounts.any { it.id==p.accountId&&it.type=="INCOME" } }
    if(income!=null)return IncomeCategories.read(s).firstOrNull { "${it.id}:${income.currency}"==income.accountId }?.name?:trDeviceMessage(ar,"Income","دخل")
    return when(e.kind) {
        EntryKind.OPENING->trDeviceMessage(ar,"Opening balance","الرصيد الافتتاحي")
        EntryKind.ADJUSTMENT->trDeviceMessage(ar,"Balance adjustment","تسوية الرصيد")
        EntryKind.REFUND->trDeviceMessage(ar,"Refund","استرداد")
        EntryKind.REVERSAL->trDeviceMessage(ar,"Reversal","قيد عكسي")
        EntryKind.INSTALLMENT->trDeviceMessage(ar,"Installment","قسط")
        else->trDeviceMessage(ar,"Transaction","معاملة")
    }
}
