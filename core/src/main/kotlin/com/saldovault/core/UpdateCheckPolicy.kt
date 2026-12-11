package com.saldovault.core

object UpdateCheckPolicy {
    const val FOREGROUND_INTERVAL_MS=60_000L
    const val REMINDER_INTERVAL_MS=30*60_000L
    fun due(now:Long,last:Long,interval:Long=FOREGROUND_INTERVAL_MS):Boolean =
        last<=0||now<last||now-last>=interval
    fun remind(now:Long,last:Long,changed:Boolean,active:Boolean):Boolean =
        changed||(!active&&due(now,last,REMINDER_INTERVAL_MS))
}
