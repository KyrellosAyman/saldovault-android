package com.saldovault.app.speech

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

class ModelInstaller(private val context:Context) {
    companion object {
        const val sha256="60ed5bc3dd14eea856493d334349b405782ddcaf0028d4b5df4088345fba2efe"
        const val size=147951465L
    }
    fun install() {
        val root=File(context.noBackupFilesDir,"models").apply { mkdirs() };val target=File(root,"ggml-base.bin");val part=File(root,"ggml-base.bin.partial")
        // The immutable LFS object is verified against the official model manifest hash before rename.
        var url=URL("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin")
        var connection:HttpsURLConnection?=null
        try {
            for(attempt in 0..5) {
                val c=url.openConnection() as HttpsURLConnection;c.connectTimeout=15000;c.readTimeout=45000;c.instanceFollowRedirects=false
                if(c.responseCode in 300..399){val location=requireNotNull(c.getHeaderField("Location"));val next=URL(url,location);require(next.protocol=="https");c.disconnect();url=next}
                else { require(c.responseCode==200);connection=c;break }
            }
            val c=requireNotNull(connection);val digest=MessageDigest.getInstance("SHA-256");var count=0L
            c.inputStream.use { input->part.outputStream().use { out->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;count+=n;require(count<=size);digest.update(buffer,0,n);out.write(buffer,0,n)};out.fd.sync() } }
            require(count==size&&digest.digest().joinToString(""){"%02x".format(it)}==sha256){"Speech model integrity check failed"}
            require(part.renameTo(target)){"Could not activate model"}
        } finally { connection?.disconnect();if(part.exists())part.delete() }
    }
}
