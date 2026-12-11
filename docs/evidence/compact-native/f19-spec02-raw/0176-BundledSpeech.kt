package com.saldovault.app.speech

import android.content.Context
import java.security.MessageDigest

/** Read the pinned recognition weights directly from the APK, without a second on-disk copy. */
object BundledSpeech {
    const val asset="ggml-base-q5_1.bin"
    const val bytes=59707625L
    const val sha="422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"
    @Volatile private var verified=false
    @Synchronized fun open(context:Context):Long {
        if(!verified) {
            val digest=MessageDigest.getInstance("SHA-256");var count=0L
            context.assets.open(asset).use { input->
                val buffer=ByteArray(65536)
                while(true) { val n=input.read(buffer);if(n<0)break;count+=n;check(count<=bytes);digest.update(buffer,0,n) }
            }
            check(count==bytes&&digest.digest().joinToString(""){"%02x".format(it)}==sha){"Bundled speech model failed validation"}
            verified=true
        }
        return WhisperNative.openAsset(context.assets,asset)
    }
}
