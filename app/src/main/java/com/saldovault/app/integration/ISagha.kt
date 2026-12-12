package com.saldovault.app.integration

import com.saldovault.core.Digits
import com.saldovault.core.GoldQuote
import org.jsoup.Jsoup
import java.time.Instant
import java.time.OffsetDateTime

internal const val GOLD_URL = "https://market.isagha.com/prices/eg"

// Read only the Egypt table. The ticker also contains USD ounces, silver and price gaps.
internal fun parseGoldQuote(bytes: ByteArray, now: Instant): GoldQuote {
    val page = Jsoup.parse(String(bytes, Charsets.UTF_8))
    val updated = page.select("time[data-testid=prices-updated]").single().attr("datetime")
    val table = page.select("table[data-testid=prices-table]").single()
    val headers = table.select("thead th").map { it.ownText().trim() }
    val bid = headers.indices.single { headers[it] == "شراء" }
    val ask = headers.indices.single { headers[it] == "بيع" }
    val rows = table.select("tbody tr[data-testid=prices-row]")
    val prices = GoldQuote.listed.associateWith { karat ->
        val row = rows.single { it.attr("data-unit") == karat.toString() }
        val cells = row.select("td")
        require(cells.size == headers.size && Digits.normalize(cells.first()!!.text()) == "عيار $karat")
        fun price(index: Int): java.math.BigDecimal {
            val cell = cells[index]
            require(cell.ownText().trim() == "ج.م" && !cell.hasAttr("data-gap"))
            val text = Digits.normalize(cell.select("[data-testid=price-figure]").single().text())
            require(text.matches(Regex("""(?:\d{1,8}|\d{1,3}(?:,\d{3}){1,2})(?:\.\d{1,4})?""")))
            return text.replace(",", "").toBigDecimal()
        }
        price(bid).also { require(it <= price(ask)) }
    }
    return GoldQuote(prices, OffsetDateTime.parse(updated).toInstant(), now)
}
