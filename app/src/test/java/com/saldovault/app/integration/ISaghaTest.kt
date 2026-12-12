package com.saldovault.app.integration

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class ISaghaTest {
    private val now = Instant.parse("2026-12-12T07:00:00Z")
    private fun row(k: String, buy: String, sell: String) = """
        <tr data-testid="prices-row" data-unit="$k"><td><span>عيار $k</span></td>
        <td><span data-testid="price-figure">$sell</span> ج.م</td>
        <td data-gap="positive"><span data-testid="price-figure">250</span> ج.م</td>
        <td><span data-testid="price-figure">$buy</span> ج.م</td>
        <td>212</td><td>-10</td><td>-0.17%</td></tr>"""
    private val page = """
        <time datetime="2026-12-11T23:58:42+02:00" data-testid="prices-updated"></time>
        <table data-testid="prices-table"><thead><tr>
        <th>العيار</th><th>بيع</th><th>الفجوة السعرية (بيع)</th><th>شراء<small>تفاصيل</small></th>
        <th>الفجوة السعرية (شراء)</th><th>التغيير</th><th>%</th></tr></thead><tbody>
        ${row("ounce","3500","3505")}${row("21","5,900","5950")}${row("24","6742.75","6800")}
        ${row("18","5057.25","5100")}${row("22","6181","6233.25")}${row("14","٣٩٣٣٫٢٥","3966.75")}
        </tbody></table>"""
    @Test fun choosesDealerBidByHeaderAndKarat() {
        val quote = parseGoldQuote(page.toByteArray(),now)
        assertEquals(Instant.parse("2026-12-11T21:58:42Z"),quote.quotedAt)
        assertEquals("5900",quote.buyEgpPerGram.getValue(21).toPlainString())
        assertEquals("3933.25",quote.buyEgpPerGram.getValue(14).toPlainString())
        assertEquals(5,quote.buyEgpPerGram.size)
    }
    @Test fun rejectsAmbiguousNonEgpIncompleteCrossedAndFutureQuotes() {
        for (bad in listOf(page.replace("ج.م","USD"),page.replace("5,900","6000"),
            page.replace("شراء<","قيمة<"),page.replace("2026-","2027-"),page.replace("5,900","0"),
            page.replace("5,900","59,00"),page.replace("data-unit=\"21\"","data-unit=\"24\""),
            page.replace("</tbody>",row("21","5800","5950")+"</tbody>"),"<html>Offline</html>")) {
            assertTrue(runCatching { parseGoldQuote(bad.toByteArray(),now) }.isFailure)
        }
    }
}
