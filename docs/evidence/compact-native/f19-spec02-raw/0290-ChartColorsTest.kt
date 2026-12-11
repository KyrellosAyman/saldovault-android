package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class ChartColorsTest {
    @Test fun personalAndDefaultAccentsRemainVisibleInBothThemes() {
        for(raw in listOf(0xFFD9B76A,0xFF66D0AE,0xFF8DB7F2,0xFFE7A36D,0xFFE69BB5,0xFFBAA1E4,0xFF000000,0xFFFFFFFF))for(bg in listOf(0xFFFFFFFF,0xFF15171D)) {
            assertTrue(ChartColors.contrast(ChartColors.visible(raw.toInt(),bg.toInt()),bg.toInt())>=3.0)
        }
    }
    @Test fun AccentsWithSufficientContrastArePreserved() {
        val gold=0xFFD9B76A.toInt();assertEquals(gold,ChartColors.visible(gold,0xFF15171D.toInt()))
    }
}
