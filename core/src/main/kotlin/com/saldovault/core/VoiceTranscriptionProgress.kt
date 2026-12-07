package com.saldovault.core

/** Progress is based on committed unique PCM samples, not elapsed time or overlap.
 * 100% is reserved for the durable final transcript/draft commit. */
object VoiceTranscriptionProgress {
    fun percent(processedSamples:Int,totalSamples:Int,complete:Boolean=false):Int {
        if(complete)return 100
        if(totalSamples<=0)return 0
        val done=processedSamples.coerceIn(0,totalSamples).toLong()
        return ((done*100L)/totalSamples).toInt().coerceIn(0,99)
    }
}
