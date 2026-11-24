package com.saldovault.core

data class AudioSlice(val samples:ShortArray,val overlapSamples:Int,val startSample:Long,val newSamples:Int)

/**
 * Pause-aware cuts retain every input sample; VAD never deletes quiet speech or original audio.
 * [minPauseCutSamples] and [quietFramesToCut] default to the shipped values (64000 samples = 4 s buffered, 15 quiet 512-frames = 480 ms).
 * Production code constructs SpeechWindows() and is unchanged; the parameters exist for the lab segmentation diagnostic only.
 */
class SpeechWindows(private val minPauseCutSamples:Int=64000,private val quietFramesToCut:Int=15) {
    init{require(minPauseCutSamples in 512..128000&&quietFramesToCut>=1)}
    private val buffer=ShortArray(128000)
    private var used=0
    private var total=0L
    private var overlap=ShortArray(0)
    private var speechSeen=false
    private var quietFrames=0
    private var finished=false
    fun accept(frame:ShortArray,speech:Boolean):AudioSlice? {
        check(!finished);require(frame.size==512)
        frame.copyInto(buffer,used);used+=frame.size;total+=frame.size
        if(speech){speechSeen=true;quietFrames=0}else quietFrames++
        return if(used==buffer.size||used>=minPauseCutSamples&&speechSeen&&quietFrames>=quietFramesToCut)emit()else null
    }
    fun finish(tail:ShortArray=ShortArray(0)):AudioSlice? {
        if(finished)return null
        require(tail.size<512)
        tail.copyInto(buffer,used);used+=tail.size;total+=tail.size;finished=true
        return try { if(used>0)emit()else null }finally{buffer.fill(0);overlap.fill(0)}
    }
    private fun emit():AudioSlice {
        val samples=ShortArray(overlap.size+used)
        overlap.copyInto(samples);buffer.copyInto(samples,overlap.size,0,used)
        val result=AudioSlice(samples,overlap.size,total-used-overlap.size,used)
        overlap.fill(0);overlap=buffer.copyOfRange(maxOf(0,used-16000),used)
        buffer.fill(0);used=0;speechSeen=false;quietFrames=0
        return result
    }
}
