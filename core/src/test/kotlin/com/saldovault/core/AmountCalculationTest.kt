package com.saldovault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AmountCalculationTest {
    @Test fun arithmeticUsesExactMinorUnitsAndArabicDigits() {
        assertEquals(Money(1110,Currency.EGP),AmountOperation.ADD.calculate("١٠٫١٠","١",Currency.EGP))
        assertEquals(Money(500,Currency.USD),AmountOperation.SUBTRACT.calculate("9.5","4.5",Currency.USD))
        assertEquals(Money(101,Currency.EUR),AmountOperation.MULTIPLY.calculate("2.02","0.5",Currency.EUR))
        assertEquals(Money(334,Currency.EGP),AmountOperation.DIVIDE.calculate("10.03","3",Currency.EGP))
    }

    @Test fun roundingAndRefusalNeverReturnAnInvalidExpense() {
        assertEquals(Money(100,Currency.EGP),AmountOperation.DIVIDE.calculate("2.01","2",Currency.EGP))
        assertThrows(IllegalArgumentException::class.java) { AmountOperation.DIVIDE.calculate("2.01","٠٫٠",Currency.EGP) }
        assertThrows(IllegalArgumentException::class.java) { AmountOperation.SUBTRACT.calculate("2.01","3",Currency.EGP) }
        assertThrows(ArithmeticException::class.java) { AmountOperation.MULTIPLY.calculate("999999999999999","100000",Currency.EGP) }
    }
}
