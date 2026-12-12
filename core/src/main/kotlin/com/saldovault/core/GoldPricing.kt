package com.saldovault.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/** iSagha Egypt dealer bids. Each listed karat already includes its purity. */
data class GoldQuote(val buyEgpPerGram: Map<Int, BigDecimal>, val quotedAt: Instant, val fetchedAt: Instant) {
    companion object { val listed = setOf(14,18,21,22,24) }
    init {
        require(buyEgpPerGram.keys == listed)
        require(buyEgpPerGram.values.all { it.signum()>0 && it.precision()<=12 && it.scale() in 0..4 })
        require(listed.sorted().map { buyEgpPerGram.getValue(it) }.zipWithNext().all { (a,b) -> a < b })
        require(quotedAt <= fetchedAt.plusSeconds(300))
    }
    fun staleAt(now: Instant) = now > quotedAt.plusSeconds(86400)

    // Only unlisted purities (e.g. 9K) use an explicitly labelled local 24K estimate.
    fun valueMinor(grams: BigDecimal, karat: Int, currency: Currency, fx: FxSnapshot? = null): Long {
        require(grams.signum() > 0 && karat in 1..24)
        val direct = buyEgpPerGram[karat]
        var numerator = grams * (direct ?: (buyEgpPerGram.getValue(24) * karat.toBigDecimal()))
        var denominator = if (direct != null) BigDecimal.ONE else BigDecimal(24)
        if (currency != Currency.EGP) {
            val rates = requireNotNull(fx).perUsd
            numerator *= rates.getValue(currency)
            denominator *= rates.getValue(Currency.EGP)
        }
        return numerator.movePointRight(2).divide(denominator, 0, RoundingMode.HALF_EVEN)
            .toBigIntegerExact().checkedLongValue()
    }
}

object GoldWeight {
    fun name(grams: BigDecimal, karat: Int): String {
        require(grams.signum()>0 && karat in 1..24)
        return grams.stripTrailingZeros().toPlainString() + " g · " + karat + "K"
    }

    fun newHolding(id: String, weight: String, karat: Int, currency: Currency, paid: Long?): ManualAssetHeader {
        val raw = Digits.normalize(weight).trim()
        require(raw.length <= 80 && raw.matches(Regex("""\d+(?:\.\d+)?""")) && raw.toBigDecimal().signum()>0) {
            "Enter gold weight in grams."
        }
        return ManualAssets.normalize(ManualAssetHeader(id, name(raw.toBigDecimal(), karat),
            ManualAssetKind.GOLD, currency, paid, raw, "g ${karat}K"))
    }
    fun grams(header: ManualAssetHeader): BigDecimal? {
        if (header.kind != ManualAssetKind.GOLD) return null
        val quantity = header.units?.let(Digits::normalize)?.trim()?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return null
        val unit = header.unitLabel?.lowercase()?.trim().orEmpty()
        val base = unit.replace(Regex("""\s+\d{1,2}k$"""), "")
        return when(base) {
            "g","gram","grams","جرام","غرام","جم","غ" -> quantity
            "oz","ounce","ounces","troy oz","أونصة","اونصة" -> quantity.multiply(BigDecimal("31.1034768"))
            else -> null
        }
    }
    fun karat(header: ManualAssetHeader): Int? = Regex("""(?:^|\s)(\d{1,2})k$""", RegexOption.IGNORE_CASE)
        .find(header.unitLabel.orEmpty())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..24 }
}

/** Historical recognition of a new gold holding is its entire paid purchase price.
 * A quote is only a fallback when the original purchase price is unknown.
 * Current wealth valuation uses GoldQuote independently of the recorded purchase.
 */
object GoldPurchase {
    fun initialRecognitionMinor(header: ManualAssetHeader, spotEstimateMinor: Long?): Long {
        require(header.kind == ManualAssetKind.GOLD)
        require(header.costBasisMinor == null || header.costBasisMinor >= 0)
        require(spotEstimateMinor == null || spotEstimateMinor >= 0)
        return header.costBasisMinor ?: spotEstimateMinor ?: 0L
    }
}
