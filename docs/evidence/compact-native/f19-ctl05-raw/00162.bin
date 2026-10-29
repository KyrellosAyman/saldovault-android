package com.saldovault.app.speech

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest

/** Small, bundled MIT model; all recognition weights and audio stay on the phone. */
object BoundaryModel {
    private const val name="ggml-silero-v6.2.0.bin"
    private const val sha="2aa269b785eeb53a82983a20501ddf7c1d9c48e33ab63a41391ac6c9f7fb6987"
    fun ensure(context:Context):File {
        val folder=File(context.noBackupFilesDir,"models").apply { check(mkdirs()||isDirectory) }
        val file=AtomicFile(File(folder,name))
        fun valid(bytes:ByteArray)=bytes.size==885098&&MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}==sha
        if(file.baseFile.exists()&&valid(file.readFully()))return file.baseFile
        val bytes=context.assets.open(name).use { it.readBytes() };check(valid(bytes)) { "Bundled speech boundary model failed validation" }
        val out=file.startWrite()
        try { out.write(bytes);file.finishWrite(out) }catch(e:Exception){file.failWrite(out);throw e}
        return file.baseFile
    }
}
