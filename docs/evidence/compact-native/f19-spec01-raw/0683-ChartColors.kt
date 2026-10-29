package com.saldovault.core

import kotlin.math.pow
import kotlin.math.roundToInt

/** Keep personal accents while ensuring chart marks contrast with the current surface. */
object ChartColors {
    private fun channel(c:Int,shift:Int)=(c ushr shift) and 255
    private fun luminance(c:Int):Double {
        fun linear(v:Int):Double { val x=v/255.0;return if(x<=0.04045)x/12.92 else ((x+0.055)/1.055).pow(2.4) }
        return 0.2126*linear(channel(c,16))+0.7152*linear(channel(c,8))+0.0722*linear(channel(c,0))
    }
    fun contrast(a:Int,b:Int):Double { val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05) }
    fun visible(accent:Int,background:Int):Int {
        if(contrast(accent,background)>=3.0)return accent
        val destination=if(contrast(-1,background)>contrast(0xff000000.toInt(),background))-1 else 0xff000000.toInt()
        for(step in 1..100) {
            fun blend(shift:Int)=(channel(accent,shift)+(channel(destination,shift)-channel(accent,shift))*step/100.0).roundToInt()
            val mixed=0xff000000.toInt() or (blend(16) shl 16) or (blend(8) shl 8) or blend(0)
            if(contrast(mixed,background)>=3.0)return mixed
        }
        return destination
    }
}
