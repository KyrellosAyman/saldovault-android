package com.saldovault.core

import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant

/** English-digit grouping for display only. Ledger amounts remain exact integer cents. */
object MoneyDisplay {
    fun grouped(minor: BigInteger): String {
        val plain = BigDecimal(minor, 2).stripTrailingZeros().toPlainString()
        val negative = plain.startsWith("-")
        val parts = plain.removePrefix("-").split('.')
        val integer = parts[0].reversed().chunked(3).joinToString(",").reversed()
        return (if (negative) "-" else "") + integer + (parts.getOrNull(1)?.let { ".$it" } ?: "")
    }
    fun grouped(minor: Long) = grouped(BigInteger.valueOf(minor))
}

enum class Currency { EGP, EUR, USD }

data class Money(val minor: Long, val currency: Currency) {
    fun decimal(): BigDecimal = BigDecimal.valueOf(minor, 2)
    operator fun plus(other: Money): Money {
        require(currency == other.currency) { "Cannot add different native currencies" }
        return copy(minor = Math.addExact(minor, other.minor))
    }
    companion object {
        fun parse(value: String, currency: Currency): Money {
            val normalized = Digits.normalize(value).trim()
            require(normalized.matches(Regex("[+-]?\\d+(?:\\.\\d{1,2})?"))) { "Use an exact amount with at most two decimal places" }
            return Money(BigDecimal(normalized).movePointRight(2).longValueExact(), currency)
        }
    }
}

object Digits {
    fun normalize(value: String): String = buildString {
        value.forEach { c -> append(when(c) {
            in '٠'..'٩' -> '0' + (c - '٠')
            in '۰'..'۹' -> '0' + (c - '۰')
            '٫' -> '.'
            '٬' -> ','
            else -> c
        }) }
    }
}

data class FxSnapshot(
    val id: String, val provider: String, val effectiveAt: Instant,
    val fetchedAt: Instant, val nextUpdateAt: Instant?, val perUsd: Map<Currency, BigDecimal>
) {
    init {
        require(id.isNotBlank() && provider.isNotBlank())
        require(perUsd.keys.containsAll(Currency.entries)) { "One complete snapshot is required" }
        require(perUsd.values.all { it.signum() > 0 && it.precision() <= 30 && it.scale() <= 20 })
        require(perUsd.getValue(Currency.USD).compareTo(BigDecimal.ONE) == 0)
        require(effectiveAt <= fetchedAt.plusSeconds(300)) { "Future rate snapshot" }
        require(nextUpdateAt == null || nextUpdateAt > effectiveAt)
    }
    fun convert(money: Money, target: Currency): Money = Money(
        MinorUnitSum().apply { add(money.minor,perUsd.getValue(target),perUsd.getValue(money.currency)) }.rounded(), target
    )
    fun refreshDueAt(now: Instant): Boolean = now >= (nextUpdateAt ?: effectiveAt.plusSeconds(86400))
    fun staleAt(now: Instant): Boolean = now > (nextUpdateAt?.plusSeconds(6 * 3600) ?: effectiveAt.plusSeconds(36 * 3600))
    fun acceptsAfter(previous: FxSnapshot?): Boolean = previous == null || effectiveAt >= previous.effectiveAt
}

data class Valuation(val total: Money, val missingCurrencies: Set<Currency>) { val complete: Boolean get() = missingCurrencies.isEmpty() }

object Valuator {
    fun total(balances: List<Money>, target: Currency, snapshot: FxSnapshot?): Valuation {
        val sum = MinorUnitSum()
        val missing = mutableSetOf<Currency>()
        for (money in balances) {
            if (money.currency == target) sum.add(money.minor)
            else if (snapshot != null) sum.add(money.minor,snapshot.perUsd.getValue(target),snapshot.perUsd.getValue(money.currency))
            else if (money.minor != 0L) missing += money.currency
        }
        return Valuation(Money(sum.rounded(), target), missing)
    }
}

/** Exact fractions prevent an intermediate decimal rounding from creating a half-cent tie. */
internal class MinorUnitSum {
    private var numerator=BigInteger.ZERO
    private var denominator=BigInteger.ONE
    fun add(minor:Long,multiplier:BigDecimal=BigDecimal.ONE,divisor:BigDecimal=BigDecimal.ONE) {
        if(minor==0L)return
        var n=BigInteger.valueOf(minor)*multiplier.unscaledValue()
        var d=divisor.unscaledValue()
        val scale=Math.subtractExact(divisor.scale(),multiplier.scale())
        if(scale>0)n*=BigInteger.TEN.pow(scale)else if(scale<0)d*=BigInteger.TEN.pow(Math.negateExact(scale))
        val common=denominator.gcd(d)
        numerator=numerator*(d/common)+n*(denominator/common)
        denominator*=d/common
        val reduction=numerator.gcd(denominator)
        numerator/=reduction;denominator/=reduction
    }
    fun rounded():Long {
        val parts=numerator.divideAndRemainder(denominator)
        val distance=parts[1].abs().shiftLeft(1).compareTo(denominator)
        val up=distance>0||distance==0&&parts[0].testBit(0)
        return (if(up)parts[0]+BigInteger.valueOf(numerator.signum().toLong())else parts[0]).checkedLongValue()
    }
}

internal fun BigInteger.checkedLongValue():Long {
    // BigInteger.longValueExact() is available from Android API 31.
    if(bitLength()>=Long.SIZE_BITS)throw ArithmeticException("BigInteger out of long range")
    return toLong()
}
