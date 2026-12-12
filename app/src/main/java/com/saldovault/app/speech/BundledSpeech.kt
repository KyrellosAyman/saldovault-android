package com.saldovault.app.speech

import android.content.Context
import java.security.MessageDigest

/** Both pinned models run directly from the APK. Verify each independently once per process. */
object BundledSpeech {
    const val asset="ggml-base-q5_1.bin"
    const val bytes=59707625L
    const val sha="422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"
    private const val bilingualAsset="ggml-egyptian-q5_1.bin"
    private const val bilingualSha="932a7076513c5eced3dcb1353d1722c2eca090d47a290abe4b7709958875ca71"
    private val verified=mutableSetOf<String>()
    @Synchronized fun open(context:Context, enhanced:Boolean=false):Long {
        val file = if(enhanced) bilingualAsset else asset
        if(file !in verified) {
            val digest=MessageDigest.getInstance("SHA-256")
            var count=0L
            context.assets.open(file).use { input ->
                val buffer=ByteArray(65536)
                while(true) {
                    val n=input.read(buffer)
                    if(n<0)break
                    digest.update(buffer,0,n)
                    count+=n
                }
            }
            val expectedBytes=if(enhanced) 190085487L else bytes
            val expectedDigest=if(enhanced) bilingualSha else sha
            check(count==expectedBytes && digest.digest().joinToString(""){"%02x".format(it)}==expectedDigest) {
                "Bundled speech model failed validation"
            }
            verified.add(file)
        }
        return WhisperNative.openAsset(context.assets,file)
    }
}
