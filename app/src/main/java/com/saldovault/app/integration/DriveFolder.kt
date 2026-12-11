package com.saldovault.app.integration

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.saldovault.app.data.objects
import java.net.URLEncoder

fun interface DriveJsonTransport {
    fun request(url:String,method:String,token:String,body:ByteArray?):ByteArray
}
internal val nativeDriveTransport=DriveJsonTransport { url,method,token,body->SafeHttp.request(url,method,token,if(body!=null)"application/json; charset=UTF-8"else null,body) }

/** Find with the current account token; never trust a different account's cached folder ID. */
internal class DriveFolder(private val transport:DriveJsonTransport=nativeDriveTransport) {
    companion object {
        private val lock=Mutex()
        const val mime="application/vnd.google-apps.folder"
        const val name="SaldoVault"
    }
    suspend fun find(token:String,guard:suspend ()->Unit={}):String?=withContext(Dispatchers.IO) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive();guard()
        val q="trashed = false and mimeType = '$mime' and (name = '$name' or (appProperties has { key='app' and value='saldovault' } and appProperties has { key='role' and value='backup-folder' }))"
        val response=JSONObject(String(transport.request("https://www.googleapis.com/drive/v3/files?q=${URLEncoder.encode(q,"UTF-8")}&fields=files(id,shared,ownedByMe)&orderBy=createdTime&pageSize=100","GET",token,null)))
        kotlinx.coroutines.currentCoroutineContext().ensureActive();guard()
        val files=response.getJSONArray("files")
        if(files.length()==0)null else {
            val folder=files.objects().firstOrNull { !it.optBoolean("shared",false)&&it.optBoolean("ownedByMe",true) }
                ?:throw IllegalArgumentException("Choose a private SaldoVault folder in your Google Drive.")
            checkedId(folder.getString("id"))
        }
    }
    suspend fun ensure(token:String,guard:suspend ()->Unit={}):String=withContext(Dispatchers.IO) { lock.withLock {
        find(token,guard)?:run {
            val metadata=JSONObject().put("name",name).put("mimeType",mime).put("parents",org.json.JSONArray().put("root")).put("appProperties",JSONObject().put("app","saldovault").put("role","backup-folder"))
            kotlinx.coroutines.currentCoroutineContext().ensureActive();guard()
            val id=checkedId(JSONObject(String(transport.request("https://www.googleapis.com/drive/v3/files?fields=id","POST",token,metadata.toString().toByteArray()))).getString("id"))
            kotlinx.coroutines.currentCoroutineContext().ensureActive();guard();id
        }
    } }
    private fun checkedId(id:String):String { require(Regex("[A-Za-z0-9_-]+").matches(id)){"Invalid Drive folder ID"};return id }
}
