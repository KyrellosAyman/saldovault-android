package com.saldovault.app.integration

import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONObject
import java.time.*

object BudgetPlans {
    fun start(row:DocumentRow):YearMonth {
        val j=JSONObject(row.payload)
        // Older budgets used Cairo; changing home zone must not rewrite their original month.
        return if(j.has("startedMonth"))YearMonth.parse(j.getString("startedMonth"))else YearMonth.from(Instant.ofEpochMilli(row.updatedAt).atZone(ZoneId.of("Africa/Cairo")))
    }
    fun rules(row:DocumentRow):List<BudgetRule> {
        val j=JSONObject(row.payload)
        return if(j.has("rules"))j.getJSONArray("rules").objects().map { BudgetRule(YearMonth.parse(it.getString("effective")),it.getLong("target"),BudgetRollover.valueOf(it.getString("rollover"))) }else listOf(BudgetRule(start(row),j.getLong("target"),BudgetRollover.RESET))
    }
    fun periods(s:VaultState,row:DocumentRow,through:YearMonth):List<BudgetPeriod> {
        val j=JSONObject(row.payload);val started=start(row);if(through<started)return emptyList()
        val accounts=s.accounts.map { it.domain() };val fx=s.fxSnapshots();val currency=Currency.valueOf(j.getString("currency"))
        return BudgetCalendar.periods(started,through,rules(row)){month->FinancialReports.total(accounts,s.entries,fx,AccountType.EXPENSE,currency,ReportScope(month.atDay(1),month.atEndOfMonth(),j.optional("account"),j.optional("category")),s.homeZone())}
    }
    fun validate(row:DocumentRow) {
        val j=JSONObject(row.payload);require(j.getLong("target")>0&&j.getString("name").isNotBlank());Currency.valueOf(j.getString("currency"))
        val rules=rules(row);require(rules.isNotEmpty()&&rules.map { it.effective }.distinct().size==rules.size&&rules.minOf { it.effective }==start(row))
    }
}
