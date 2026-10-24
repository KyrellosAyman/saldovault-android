package com.saldovault.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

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
    fun convertUnrounded(money: Money, target: Currency): BigDecimal =
        money.decimal().multiply(perUsd.getValue(target)).divide(perUsd.getValue(money.currency), 20, RoundingMode.HALF_EVEN)
    fun convert(money: Money, target: Currency): Money = Money(
        convertUnrounded(money, target).movePointRight(2).setScale(0, RoundingMode.HALF_EVEN).longValueExact(), target
    )
    fun refreshDueAt(now: Instant): Boolean = now >= (nextUpdateAt ?: effectiveAt.plusSeconds(86400))
    fun staleAt(now: Instant): Boolean = now > (nextUpdateAt?.plusSeconds(6 * 3600) ?: effectiveAt.plusSeconds(36 * 3600))
    fun acceptsAfter(previous: FxSnapshot?): Boolean = previous == null || effectiveAt >= previous.effectiveAt
}

data class Valuation(val total: Money, val missingCurrencies: Set<Currency>) { val complete: Boolean get() = missingCurrencies.isEmpty() }

object Valuator {
    fun total(balances: List<Money>, target: Currency, snapshot: FxSnapshot?): Valuation {
        var sum = BigDecimal.ZERO
        val missing = mutableSetOf<Currency>()
        for (money in balances) {
            if (money.currency == target) sum += money.decimal()
            else if (snapshot != null) sum += snapshot.convertUnrounded(money, target)
            else if (money.minor != 0L) missing += money.currency
        }
        return Valuation(Money(sum.movePointRight(2).setScale(0, RoundingMode.HALF_EVEN).longValueExact(), target), missing)
    }
}
