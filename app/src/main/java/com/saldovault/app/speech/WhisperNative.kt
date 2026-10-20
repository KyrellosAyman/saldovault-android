package com.saldovault.app.speech

object WhisperNative {
    init { System.loadLibrary("vaultwhisper") }
    external fun open(path:String):Long
    external fun transcribe(handle:Long,samples:FloatArray,threads:Int):ByteArray?
    external fun close(handle:Long)
}
