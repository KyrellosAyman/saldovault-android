package com.saldovault.app.integration

import android.content.Context
import com.saldovault.app.data.VaultRepository
import com.saldovault.core.FramedBackup
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.URL
import java.security.MessageDigest
import java.time.Instant

/** Resumable 1 MB requests, server-confirmed offsets, download/hash verification before success. */
class DriveFiles(private val context:Context,private val repo:VaultRepository) {
    private fun digest(file:File):ByteArray=MessageDigest.getInstance("SHA-256").run { file.inputStream().use { input->val b=ByteArray(65536);while(true){val n=input.read(b);if(n<0)break;update(b,0,n)} };digest() }
    suspend fun upload(token:String,password:CharArray):String=withContext(Dispatchers.IO) {
        val include=repo.metadata(listOf("setting")).setting("backupAudio","false")=="true"
        val file=PortableBackup(context,repo).create(password,include)
        var remote:File?=null
        try {
            val folder=DriveFolder().ensure(token)
            val metadata=JSONObject().put("parents",org.json.JSONArray().put(folder)).put("name","SaldoVault-${Instant.now()}.svbackup").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("app","saldovault").put("format","2").put("verified","false"))
            val json=metadata.toString().toByteArray()
            val start=SafeHttp.stream("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id","POST",token,mapOf("Content-Type" to "application/json; charset=UTF-8","X-Upload-Content-Type" to "application/octet-stream","X-Upload-Content-Length" to file.length().toString()),json.size.toLong(),{it.write(json)})
            val location=requireNotNull(start.header("Location"));val url=URL(location);require(url.protocol=="https"&&url.host=="www.googleapis.com"&&url.path=="/upload/drive/v3/files") { "Unexpected Drive upload endpoint" }
            var offset=0L;var id:String?=null;var attempts=0
            RandomAccessFile(file,"r").use { input->while(offset<file.length()) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val size=minOf(1024*1024L,file.length()-offset).toInt();val chunk=ByteArray(size);input.seek(offset);input.readFully(chunk)
                val result=try { SafeHttp.stream(location,"PUT",token,mapOf("Content-Type" to "application/octet-stream","Content-Range" to "bytes $offset-${offset+size-1}/${file.length()}"),size.toLong(),{it.write(chunk)}) }
                catch(e:Exception) {
                    if(e is kotlinx.coroutines.CancellationException)throw e
                    require(++attempts<=5) { "Drive upload interrupted. Retry when connected." }
                    SafeHttp.stream(location,"PUT",token,mapOf("Content-Range" to "bytes */${file.length()}"),0,{})
                }finally { chunk.fill(0) }
                if(result.status in 200..299){id=JSONObject(String(result.bytes)).getString("id");offset=file.length()}
                else {
                    val range=result.header("Range")
                    val next=if(range==null)0L else requireNotNull(Regex("bytes=0-([0-9]+)").matchEntire(range)).groupValues[1].toLong()+1
                    require(next in offset..minOf(offset+size,file.length())) { "Invalid upload acknowledgement" }
                    if(next==offset)require(++attempts<=5){"Drive upload made no progress"}else attempts=0
                    offset=next
                }
            } }
            val uploaded=requireNotNull(id);remote=download(token,uploaded)
            require(MessageDigest.isEqual(digest(file),digest(remote!!))) { "Uploaded backup verification failed" }
            val properties=JSONObject().put("appProperties",JSONObject().put("app","saldovault").put("format","2").put("verified","true")).toString().toByteArray()
            SafeHttp.stream("https://www.googleapis.com/drive/v3/files/$uploaded","PATCH",token,mapOf("Content-Type" to "application/json"),properties.size.toLong(),{it.write(properties)})
            repo.setting("backupLastSuccess",Instant.now().toString());uploaded
        }finally { file.delete();remote?.delete();password.fill('\u0000') }
    }
    suspend fun download(token:String,id:String):File=withContext(Dispatchers.IO) {
        require(Regex("[A-Za-z0-9_-]+").matches(id));val file=File.createTempFile("drive-",".svbackup",context.cacheDir)
        try { SafeHttp.stream("https://www.googleapis.com/drive/v3/files/$id?alt=media","GET",token,read={input->file.outputStream().use { out->
            val buffer=ByteArray(65536);var size=0L;while(true){val n=input.read(buffer);if(n<0)break;size+=n;require(size<=FramedBackup.MAX_BYTES+4*1024*1024){"Backup exceeds limit"};out.write(buffer,0,n)}
        } });file }catch(e:Exception){file.delete();throw e}
    }
}
