package com.saldovault.app.integration

import com.saldovault.core.*
import org.json.JSONObject
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.saldovault.app.data.VaultRepository
import javax.net.ssl.HttpsURLConnection

class RemoteFailure(val status:Int,val retryAt:Instant?=null):Exception("Remote request failed ($status)")
internal fun retryAfter(value:String?,now:Instant):Instant?=value?.trim()?.let { text->
    runCatching { text.toLongOrNull()?.takeIf { it>=0 }?.let { now.plusSeconds(it) }?:ZonedDateTime.parse(text,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()?.let { maxOf(now,it) }
}
object SafeHttp {
    data class Response(val status:Int,val headers:Map<String,List<String>>,val bytes:ByteArray) {
        fun header(name:String)=headers.entries.firstOrNull { it.key.equals(name,true) }?.value?.firstOrNull()
    }
    fun stream(url:String,method:String,token:String?,headers:Map<String,String> = emptyMap(),length:Long=0,write:((java.io.OutputStream)->Unit)?=null,read:((java.io.InputStream)->Unit)?=null):Response {
        val parsed=URL(url);require(parsed.protocol=="https"&&parsed.host=="www.googleapis.com")
        val c=parsed.openConnection() as HttpsURLConnection
        try {
            c.connectTimeout=15000;c.readTimeout=60000;c.instanceFollowRedirects=false;c.requestMethod=method
            if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
            headers.forEach { (k,v)->c.setRequestProperty(k,v) }
            if(write!=null){c.doOutput=true;c.setFixedLengthStreamingMode(length);c.outputStream.use(write)}
            val status=c.responseCode
            if(status !in 200..299&&status!=308)throw RemoteFailure(status)
            var bytes=ByteArray(0)
            if(status!=204)c.inputStream.use { input->if(read!=null)read(input)else {
                val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192)
                while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=2*1024*1024);out.write(b,0,n)};bytes=out.toByteArray()
            } }
            return Response(status,c.headerFields.filterKeys { it!=null },bytes)
        }finally { c.disconnect() }
    }
    fun request(url:String,method:String="GET",token:String?=null,contentType:String?=null,body:ByteArray?=null,maxBytes:Int=2*1024*1024):ByteArray {
        val parsed=URL(url);require(parsed.protocol=="https")
        val c=parsed.openConnection() as HttpsURLConnection
        try {
            c.connectTimeout=15000;c.readTimeout=30000;c.instanceFollowRedirects=false;c.requestMethod=method
            if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
            if(contentType!=null)c.setRequestProperty("Content-Type",contentType)
            if(body!=null){c.doOutput=true;c.setFixedLengthStreamingMode(body.size);c.outputStream.use { it.write(body) }}
            if(c.responseCode !in 200..299)throw RemoteFailure(c.responseCode,retryAfter(c.getHeaderField("Retry-After"),Instant.now()))
            return c.inputStream.use { input -> val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);var size=0;while(true){val n=input.read(buffer);if(n<0)break;size+=n;require(size<=maxBytes){"Response exceeds limit"};out.write(buffer,0,n)};out.toByteArray() }
        }finally { c.disconnect() }
    }
}
class FxClient(private val request:(String)->ByteArray={SafeHttp.request(it)},private val clock:Clock=Clock.systemUTC()) {
    internal var primaryRetryAt:Instant?=null
    fun latest():FxSnapshot {
        return try {
            primaryRetryAt?.takeIf { clock.instant()<it }?.let { throw RemoteFailure(429,it) }
            val j=JSONObject(String(request("https://open.er-api.com/v6/latest/USD"),Charsets.UTF_8))
            require(j.getString("result")=="success"&&j.getString("base_code")=="USD")
            val now=clock.instant();val effective=Instant.ofEpochSecond(j.getLong("time_last_update_unix"));val quotes=j.getJSONObject("rates")
            FxSnapshot("fx:exchangerate-api:${effective.epochSecond}","ExchangeRate-API",effective,now,Instant.ofEpochSecond(j.getLong("time_next_update_unix")),Currency.entries.associateWith { quotes.get(it.name).toString().toBigDecimal() }).also { primaryRetryAt=null }
        } catch(primary:Exception) {
            if(primary is CancellationException)throw primary
            if(primary is RemoteFailure)primaryRetryAt=primary.retryAt?:if(primary.status==429)clock.instant().plusSeconds(1200)else primaryRetryAt
            try {
                // The npm latest alias can lag beyond the daily cache window; use the maintainer's mirror.
                val j=JSONObject(String(request("https://latest.currency-api.pages.dev/v1/currencies/usd.json"),Charsets.UTF_8))
                val effective=LocalDate.parse(j.getString("date")).atStartOfDay(ZoneOffset.UTC).toInstant();val quotes=j.getJSONObject("usd")
                FxSnapshot("fx:fawaz:${effective.epochSecond}","Fawaz exchange-api",effective,clock.instant(),null,Currency.entries.associateWith { quotes.get(it.name.lowercase()).toString().toBigDecimal() })
            }catch(fallback:Exception) {
                if(fallback is CancellationException)throw fallback
                throw fallback.apply { addSuppressed(primary) }
            }
        }
    }
}

private val fxRefreshLock=Mutex()
internal suspend fun refreshFx(repo:VaultRepository,client:FxClient=FxClient(),now:Instant=Instant.now())=fxRefreshLock.withLock {
    val state=repo.metadata(listOf("fx","setting"))
    if(state.latestFx()?.refreshDueAt(now)==false)return@withLock
    val retry=state.setting("fxRetryAfter","0").toLongOrNull()?.let(Instant::ofEpochMilli)
    if(retry!=null&&now<retry)throw RemoteFailure(429,retry)
    client.primaryRetryAt=state.setting("fxPrimaryRetryAfter","0").toLongOrNull()?.let(Instant::ofEpochMilli)
    suspend fun savePrimaryDeadline() {
        val deadline=client.primaryRetryAt?.takeIf { it>now }
        if(deadline==null)repo.dao.deleteDocument("setting:fxPrimaryRetryAfter")else repo.setting("fxPrimaryRetryAfter",deadline.toEpochMilli().toString())
    }
    try {
        val fresh=client.latest();savePrimaryDeadline();repo.saveFx(fresh)
        repo.dao.deleteDocument("setting:fxRetryAfter")
    }catch(failure:Exception) {
        if(failure is CancellationException)throw failure
        savePrimaryDeadline()
        val deadline=maxOf(now.plusSeconds(1800),(failure as? RemoteFailure)?.retryAt?:now)
        repo.setting("fxRetryAfter",deadline.toEpochMilli().toString())
        throw failure
    }
}
