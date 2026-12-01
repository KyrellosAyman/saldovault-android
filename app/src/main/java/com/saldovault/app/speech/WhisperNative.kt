package com.saldovault.app.speech

object WhisperNative {
    init { System.loadLibrary("vaultwhisper") }
    external fun open(path:String):Long
    external fun openAsset(assets:android.content.res.AssetManager,name:String):Long
    external fun transcribe(handle:Long,samples:FloatArray,threads:Int):ByteArray?
    external fun transcribeWithLanguage(handle: Long, samples: FloatArray, threads: Int, arabic: Boolean): ByteArray?
    external fun detectLanguage(handle:Long,samples:FloatArray,threads:Int):String?
    external fun cancel(handle:Long)
    external fun close(handle:Long)
    external fun vadOpen(path:String):Long
    external fun speechProbability(handle:Long,frame:FloatArray):Float
    external fun vadClose(handle:Long)
}
