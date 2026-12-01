package com.saldovault.core

import java.math.BigInteger

enum class SplitMode { FIXED, PERCENTAGE }
data class SplitTemplatePart(val category:String,val value:Long)

data class SplitTemplate(
    val id:String,
    val name:String,
    val accountId:String,
    val currency:Currency,
    val merchant:String?,
    val mode:SplitMode,
    val parts:List<SplitTemplatePart>,
) {
    init {
        require(id.isNotBlank()&&accountId.isNotBlank()&&name.isNotBlank()&&name.length<=80)
        require(merchant==null||merchant.isNotBlank()&&merchant.length<=200)
        require(parts.size in 2..100&&parts.map { it.category }.distinct().size==parts.size)
        require(parts.all { it.category.isNotBlank()&&it.value>0 })
        if(mode==SplitMode.PERCENTAGE)require(partTotal()==10_000L) { "Percentages must total 100%." }
        else partTotal()
    }

    fun fixedTotal():Money?=if(mode==SplitMode.FIXED)Money(partTotal(),currency)else null

    fun allocate(total:Money):List<Pair<String,Long>> {
        require(total.currency==currency&&total.minor>0)
        if(mode==SplitMode.FIXED) {
            require(total.minor==partTotal()) { "The total must equal the fixed template amount." }
            return parts.map { it.category to it.value }
        }
        val base=BigInteger.valueOf(total.minor)
        val scaled=parts.map { (base*BigInteger.valueOf(it.value)).divideAndRemainder(BigInteger.valueOf(10_000L)) }
        val units=scaled.map { it[0].checkedLongValue() }.toMutableList()
        val remainder=Math.toIntExact(total.minor-units.sum())
        val order=parts.indices.sortedWith(compareByDescending<Int> { scaled[it][1] }.thenBy { it })
        order.take(remainder).forEach { units[it]++ }
        require(units.all { it>0 }) { "The total is too small to allocate every category." }
        return parts.indices.map { parts[it].category to units[it] }
    }

    private fun partTotal()=parts.fold(0L) { total,part->Math.addExact(total,part.value) }
}
