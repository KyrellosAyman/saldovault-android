package com.saldovault.app

import com.saldovault.core.Currency
import org.junit.Assert.*
import org.junit.Test
import java.text.Bidi

class MoneyPresentationTest {
    @Test fun recordAmountsRetainExplicitSignsInsideDirectionIsolation() {
        Currency.entries.forEach { currency->
            assertEquals("\u2066+25 ${currency.name}\u2069",money(2500,currency,signed=true))
            assertEquals("\u2066-25.5 ${currency.name}\u2069",money(-2550,currency,signed=true))
            assertEquals("\u20660 ${currency.name}\u2069",money(0,currency,signed=true))
            assertEquals("\u2066-92233720368547758.08 ${currency.name}\u2069",money(Long.MIN_VALUE,currency,signed=true))
            val text="الرصيد "+money(2500,currency,signed=true)
            val bidi=Bidi(text,Bidi.DIRECTION_RIGHT_TO_LEFT)
            assertEquals(0,bidi.getLevelAt(text.indexOf('+'))%2)
            assertEquals(bidi.getLevelAt(text.indexOf('+')),bidi.getLevelAt(text.indexOf(currency.name)))
        }
    }
    @Test fun minimumLiabilityDebtRetainsExactPositiveMagnitude() {
        val debt=java.math.BigInteger.valueOf(Long.MIN_VALUE).negate()
        Currency.entries.forEach { currency->assertEquals("\u206692233720368547758.08 ${currency.name}\u2069",money(debt,currency)) }
    }
    @Test fun nativeMoneyRetainsExactSignedValuesAndHasDirectionIsolation() {
        val examples=mapOf(0L to "0",2500L to "25",-2550L to "-25.5",Long.MIN_VALUE to "-92233720368547758.08",Long.MAX_VALUE to "92233720368547758.07")
        Currency.entries.forEach { currency->examples.forEach { (minor,decimal)->assertEquals("\u2066$decimal ${currency.name}\u2069",money(minor,currency)) } }
    }
    @Test fun negativeSignAndCurrencyRemainInAnLtrRunInsideArabic() {
        Currency.entries.forEach { currency->
            val text="المصروفات: "+money(-2550,currency)+" اليوم";val bidi=Bidi(text,Bidi.DIRECTION_RIGHT_TO_LEFT)
            val sign=text.indexOf('-');val code=text.indexOf(currency.name)
            assertTrue(sign>=0);assertTrue(code>sign)
            assertEquals("Negative sign must stay with the LTR amount",0,bidi.getLevelAt(sign)%2)
            assertEquals(bidi.getLevelAt(sign),bidi.getLevelAt(code))
        }
    }
}
