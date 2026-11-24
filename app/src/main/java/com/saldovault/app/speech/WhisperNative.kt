package com.saldovault.app.speech

object WhisperNative {
    init { System.loadLibrary("vaultwhisper") }
    external fun open(path:String):Long
    external fun openAsset(assets:android.content.res.AssetManager,name:String):Long
    /** [language] null keeps the previous automatic language choice; otherwise a Whisper language code such as "en". */
    external fun transcribeIn(handle:Long,samples:FloatArray,threads:Int,language:String?):ByteArray?
    fun transcribe(handle:Long,samples:FloatArray,threads:Int):ByteArray?=transcribeIn(handle,samples,threads,null)
    /** Whisper's probability for each requested language code, in the order requested; null on cancel or failure. Chooses nothing. */
    external fun detectLanguageAmong(handle:Long,samples:FloatArray,threads:Int,allowed:Array<String>):FloatArray?
    external fun detectLanguage(handle:Long,samples:FloatArray,threads:Int):String?
    external fun cancel(handle:Long)
    external fun close(handle:Long)
    external fun vadOpen(path:String):Long
    external fun speechProbability(handle:Long,frame:FloatArray):Float
    external fun vadClose(handle:Long)
}
