package com.saldovault.app.speech

object WhisperNative {
    init {
        // The Galaxy S25 Ultra's Adreno Vulkan path can stall during native inference
        // even after successful initialization. Retrying the same GPU repeats the
        // failure. The pinned ggml runtime interprets an empty visible-device list
        // as zero Vulkan devices and falls back to its CPU backend.
        // Configure this before loading any Whisper runtime in this process, so
        // previews, saved audio, and their retries all use the reliable backend.
        android.system.Os.setenv("GGML_VK_VISIBLE_DEVICES", "", true)
        System.loadLibrary("vaultwhisper")
        android.util.Log.i("SaldoVoice", "Whisper CPU-only compatibility mode")
    }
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
