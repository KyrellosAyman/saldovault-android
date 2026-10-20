package com.saldovault.app

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ColorContrastTest {
    private fun luminance(c:Color):Double {
        fun linear(v:Float):Double=if(v<=0.04045f)v/12.92 else ((v+0.055)/1.055).pow(2.4)
        return 0.2126*linear(c.red)+0.7152*linear(c.green)+0.0722*linear(c.blue)
    }
    private fun verify(dark:Boolean) {
        val c=vaultColorScheme(dark)
        val pairs=listOf("body" to (c.onSurface to c.surface),"background" to(c.onBackground to c.background),"caption" to(c.onSurfaceVariant to c.surface),"variant caption" to(c.onSurfaceVariant to c.surfaceVariant),"primary button" to(c.onPrimary to c.primary),"error button" to(c.onError to c.error),"selected navigation" to(c.onSecondaryContainer to c.secondaryContainer))
        (pairs+listOf("primary text" to(c.primary to c.surface),"income text" to(c.secondary to c.surface),"expense text" to(c.error to c.surface),"secondary button" to(c.onSecondary to c.secondary),"tertiary button" to(c.onTertiary to c.tertiary),"gold container" to(c.onPrimaryContainer to c.primaryContainer),"blue container" to(c.onTertiaryContainer to c.tertiaryContainer),"error container" to(c.onErrorContainer to c.errorContainer),"inverse text" to(c.inverseOnSurface to c.inverseSurface),"dialog caption" to(c.onSurfaceVariant to c.surfaceContainerHigh),"highest container caption" to(c.onSurfaceVariant to c.surfaceContainerHighest))).forEach { (name,p)->val a=luminance(p.first);val b=luminance(p.second);val ratio=(maxOf(a,b)+0.05)/(minOf(a,b)+0.05);assertTrue("$name contrast $ratio in ${if(dark)"Black Gold"else"Porcelain"}",ratio>=4.5) }
    }
    @Test fun blackGoldTextPairsMeetNormalTextContrast(){verify(true)}
    @Test fun porcelainTextPairsMeetNormalTextContrast(){verify(false)}
}
