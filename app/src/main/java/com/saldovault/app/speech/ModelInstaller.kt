package com.saldovault.app.speech

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

enum class SpeechModel(val fileName:String,val bytes:Long,val sha:String) {
    BALANCED("ggml-small.bin",487601967L,"1be3a9b2063867b937e64e2ec7483364a79917e157fa98c5d94b5c1fffea987b"),
    ACCURATE("ggml-large-v3-turbo-q5_0.bin",574041195L,"394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2")
}
class ModelInstaller(private val context:Context,private val model:SpeechModel=SpeechModel.ACCURATE) {
    companion object { private val installLock=Any() }
    fun install() = synchronized(installLock) {
        val root=File(context.noBackupFilesDir,"models").apply { mkdirs() };val target=File(root,model.fileName);val part=File(root,model.fileName+".partial")
        // The immutable LFS object is verified against the official model manifest hash before rename.
        var url=URL("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/${model.fileName}?download=true")
        var connection:HttpsURLConnection?=null
        try {
            for(attempt in 0..5) {
                val c=url.openConnection() as HttpsURLConnection;c.connectTimeout=15000;c.readTimeout=45000;c.instanceFollowRedirects=false
                if(c.responseCode in 300..399){val location=requireNotNull(c.getHeaderField("Location"));val next=URL(url,location);require(next.protocol=="https");c.disconnect();url=next}
                else { require(c.responseCode==200);connection=c;break }
            }
            val c=requireNotNull(connection);val digest=MessageDigest.getInstance("SHA-256");var count=0L
            c.inputStream.use { input->part.outputStream().use { out->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;count+=n;require(count<=model.bytes);digest.update(buffer,0,n);out.write(buffer,0,n)};out.fd.sync() } }
            require(count==model.bytes&&digest.digest().joinToString(""){"%02x".format(it)}==model.sha){"Speech model integrity check failed"}
            require(part.renameTo(target)){"Could not activate model"}
        } finally { connection?.disconnect();if(part.exists())part.delete() }
    }
}
