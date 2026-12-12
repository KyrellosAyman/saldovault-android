package com.saldovault.app

import com.saldovault.app.data.VaultState
import com.saldovault.core.EntryKind
import com.saldovault.core.JournalEntry
import com.saldovault.core.Reimbursements

/** Translate only typed, app-generated labels; the original note remains immutable. */
internal fun entryDisplayNote(entry:JournalEntry,arabic:Boolean):String {
    val note=entry.note
    return when {
        entry.kind==EntryKind.OPENING&&note=="Opening balance"->trDeviceMessage(arabic,"Opening balance","الرصيد الافتتاحي")
        Reimbursements.ownsJournal(entry.idempotencyKey)&&entry.kind==EntryKind.ADJUSTMENT->
            if(note==Reimbursements.outlayNote)trDeviceMessage(arabic,note,"الحصة المستحقة من المصروف")
            else trDeviceMessage(arabic,note,"تخصيص مبلغ محصّل")
        entry.kind==EntryKind.TRANSFER&&note.startsWith("Transfer · ")->
            if(arabic)"تحويل · \u2068${note.removePrefix("Transfer · ")}\u2069"else note
        entry.kind==EntryKind.REVERSAL&&entry.reversesId!=null&&entry.idempotencyKey.startsWith("reverse:")&&note.startsWith("Reversed: ")->
            if(arabic)"عكس القيد: \u2068${note.removePrefix("Reversed: ")}\u2069"else note
        entry.kind==EntryKind.REVERSAL&&entry.reversesId!=null&&entry.idempotencyKey.startsWith("reclassify:")&&note.startsWith("Matched to actual installment · ")->
            if(arabic)"مطابقة بقسط مسدد · \u2068${note.removePrefix("Matched to actual installment · ")}\u2069"else note
        entry.kind==EntryKind.REVERSAL&&entry.reversesId!=null&&entry.idempotencyKey.startsWith("void-allocation:")&&note.startsWith("Payment correction: ")->
            if(arabic)"تصحيح السداد: \u2068${note.removePrefix("Payment correction: ")}\u2069"else note
        entry.kind==EntryKind.EXPENSE&&entry.idempotencyKey.startsWith("restored-match:")&&note.endsWith(" · installment match undone")->if(!arabic)note else {
            val marker=" · installment match undone";var body=note;var count=0
            while(body.endsWith(marker)){body=body.removeSuffix(marker);count++}
            "\u2068$body\u2069"+" · أُلغيت مطابقة القسط".repeat(count)
        }
        note.isNotBlank()->note
        else->when(entry.kind) {
            EntryKind.EXPENSE->trDeviceMessage(arabic,"Expense","مصروف")
            EntryKind.INCOME->trDeviceMessage(arabic,"Income","دخل")
            EntryKind.TRANSFER->trDeviceMessage(arabic,"Transfer","تحويل")
            EntryKind.REFUND->trDeviceMessage(arabic,"Refund","استرداد")
            EntryKind.OPENING->trDeviceMessage(arabic,"Opening balance","الرصيد الافتتاحي")
            EntryKind.ADJUSTMENT->trDeviceMessage(arabic,"Balance adjustment","تسوية الرصيد")
            EntryKind.REVERSAL->trDeviceMessage(arabic,"Reversed record","قيد عكسي")
            EntryKind.INSTALLMENT->trDeviceMessage(arabic,"Installment payment","سداد قسط")
        }
    }
}

internal fun accountDisplayName(state:VaultState,id:String,arabic:Boolean):String {
    val row=state.accounts.firstOrNull { it.id==id }?:return trDeviceMessage(arabic,"Account unavailable","الحساب غير متاح")
    state.goldAccountName(id)?.let { return it }
    if(Reimbursements.ownsAccount(id))return trDeviceMessage(arabic,"Reimbursements","المبالغ المستحقة")
    if(row.type=="EXPENSE")state.categoryRows().firstOrNull { "${it.id}:${row.currency}"==id }?.let { return categoryName(it,arabic) }
    return when(id) {
        "equity:${row.currency}"->trDeviceMessage(arabic,"Opening equity","الأرصدة الافتتاحية")
        "income:${row.currency}"->trDeviceMessage(arabic,"Income","الدخل")
        "system:fx:${row.currency}"->trDeviceMessage(arabic,"Currency balancing","موازنة العملات")
        else->row.name
    }
}

internal fun auditPostingSummary(state:VaultState,entry:JournalEntry,arabic:Boolean):String {
    val accounts=state.userAccounts().map { it.id }.toSet()
    val postings=entry.postings.filter { it.accountId in accounts }.ifEmpty { entry.postings }
    return postings.joinToString("\n") { money(it.signedMinor,it.currency,signed=true)+" · "+accountDisplayName(state,it.accountId,arabic) }
}
