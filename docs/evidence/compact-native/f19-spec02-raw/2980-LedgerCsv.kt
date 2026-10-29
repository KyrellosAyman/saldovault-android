package com.saldovault.core

import java.math.BigDecimal

/** One posting per row retains native currencies and balanced journal identity. */
object LedgerCsv {
    private fun text(value:String):String {
        val safe=if(value.trimStart().firstOrNull() in listOf('=','+','-','@','\t','\r'))"'"+value else value
        return "\""+safe.replace("\"","\"\"")+"\""
    }
    fun export(entries:List<JournalEntry>,accounts:Map<String,Account>):String=buildString {
        append("entry_id,occurred_at,kind,account,currency,signed_amount,note,fx_snapshot,evidence,reverses\r\n")
        entries.forEach { e->e.postings.forEach { p->
            append(listOf(text(e.id),text(e.occurredAt.toString()),text(e.kind.name),text(accounts[p.accountId]?.name?:p.accountId),p.currency.name,BigDecimal.valueOf(p.signedMinor,2).toPlainString(),text(e.note),text(e.fxSnapshotId.orEmpty()),text(e.evidenceId.orEmpty()),text(e.reversesId.orEmpty())).joinToString(","));append("\r\n")
        } }
    }
}
