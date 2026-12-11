package com.saldovault.app.data

import com.saldovault.core.Currency
import java.time.DayOfWeek

internal object LedgerPreferences {
    val booleanKeys = setOf("carryOver", "quickAdd", "showDescription", "autocomplete", "subcategories", "showTransfers")
    val keys = booleanKeys + setOf("weekStart", "monthStart", "secondaryCurrency", "startScreen", "entryTime", "flowColors")
    fun validate(key:String,value:String) {
        when(key) {
            in booleanKeys -> require(value in listOf("true","false"))
            "weekStart" -> DayOfWeek.valueOf(value)
            "monthStart" -> require(value.toInt() in 1..31)
            "secondaryCurrency" -> require(value.isEmpty() || Currency.entries.any { it.name == value })
            "startScreen" -> require(value in listOf("home","daily","calendar"))
            "entryTime" -> require(value in listOf("automatic","manual"))
            "flowColors" -> require(value in listOf("standard","neutral"))
        }
    }
    fun validate(state:VaultState) { state.docs("setting").forEach { row -> row.id.removePrefix("setting:").takeIf { it in keys }?.let { validate(it,row.payload) } } }
}
internal fun VaultState.weekStart()=DayOfWeek.valueOf(setting("weekStart","MONDAY"))
internal fun VaultState.monthStart()=setting("monthStart","1").toInt().coerceIn(1,31)
internal fun VaultState.enabled(key:String,default:Boolean=false)=setting(key,default.toString())=="true"
