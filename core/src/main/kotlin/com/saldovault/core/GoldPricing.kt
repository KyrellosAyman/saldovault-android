package com.saldovault.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

data class GoldQuote(val usdPerTroyOunce: BigDecimal, val quotedAt: Instant, val fetchedAt: Instant) {
    init {
        require(usdPerTroyOunce.signum() > 0 && usdPerTroyOunce.precision() <= 24 && usdPerTroyOunce.scale() in 0..12)
        require(quotedAt <= fetchedAt.plusSeconds(300))
    }
    fun staleAt(now: Instant) = now > quotedAt.plusSeconds(86400)
    fun valueMinor(grams: BigDecimal, karat: Int, currencyPerUsd: BigDecimal): Long {
        require(grams.signum() > 0 && karat in 1..24 && currencyPerUsd.signum() > 0)
        return usdPerTroyOunce.multiply(grams).multiply(BigDecimal(karat)).multiply(currencyPerUsd)
            .movePointRight(2).divide(BigDecimal("31.1034768").multiply(BigDecimal(24)), 0, RoundingMode.HALF_EVEN).toBigIntegerExact().checkedLongValue()
    }
}
object GoldWeight {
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
