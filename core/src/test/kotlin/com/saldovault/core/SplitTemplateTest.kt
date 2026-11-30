package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class SplitTemplateTest {
    private val thirds=SplitTemplate("template","Shared groceries","cash",Currency.EGP,null,SplitMode.PERCENTAGE,
        listOf(SplitTemplatePart("groceries",3334),SplitTemplatePart("food",3333),SplitTemplatePart("utilities",3333)))

    @Test fun remaindersRespectOrderAndPreserveTheTotal() {
        assertEquals(listOf("groceries" to 34L,"food" to 34L,"utilities" to 33L),thirds.allocate(Money(101,Currency.EGP)))
        assertEquals(Long.MAX_VALUE,thirds.allocate(Money(Long.MAX_VALUE,Currency.EGP)).sumOf { it.second })
        assertThrows(IllegalArgumentException::class.java) { thirds.allocate(Money(2,Currency.EGP)) }
    }

    @Test fun invalidTemplatesAndCrossCurrencyApplicationAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { thirds.copy(parts=thirds.parts.dropLast(1)) }
        assertThrows(IllegalArgumentException::class.java) { thirds.allocate(Money(100,Currency.USD)) }
        val fixed=thirds.copy(mode=SplitMode.FIXED)
        assertEquals(Money(10_000,Currency.EGP),fixed.fixedTotal())
        assertEquals(thirds.parts.map { it.category to it.value },fixed.allocate(Money(10_000,Currency.EGP)))
        assertThrows(IllegalArgumentException::class.java) { fixed.allocate(Money(9999,Currency.EGP)) }
    }
}
