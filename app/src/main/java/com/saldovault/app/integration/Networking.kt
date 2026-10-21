package com.saldovault.app.integration

import com.saldovault.core.*
import org.json.JSONObject
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import javax.net.ssl.HttpsURLConnection

class RemoteFailure(val status:Int):Exception("Remote request failed ($status)")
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
            if(c.responseCode !in 200..299)throw RemoteFailure(c.responseCode)
            return c.inputStream.use { input -> val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);var size=0;while(true){val n=input.read(buffer);if(n<0)break;size+=n;require(size<=maxBytes){"Response exceeds limit"};out.write(buffer,0,n)};out.toByteArray() }
        }finally { c.disconnect() }
    }
}
class FxClient {
    fun latest():FxSnapshot {
        return try {
            val j=JSONObject(String(SafeHttp.request("https://open.er-api.com/v6/latest/USD")))
            require(j.getString("result")=="success"&&j.getString("base_code")=="USD")
            val now=Instant.now();val effective=Instant.ofEpochSecond(j.getLong("time_last_update_unix"));val quotes=j.getJSONObject("rates")
            FxSnapshot("fx:exchangerate-api:${effective.epochSecond}","ExchangeRate-API",effective,now,Instant.ofEpochSecond(j.getLong("time_next_update_unix")),Currency.entries.associateWith { quotes.get(it.name).toString().toBigDecimal() })
        } catch(primary:Exception) {
            val j=JSONObject(String(SafeHttp.request("https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json")))
            val effective=LocalDate.parse(j.getString("date")).atStartOfDay(ZoneOffset.UTC).toInstant();val quotes=j.getJSONObject("usd")
            FxSnapshot("fx:fawaz:${effective.epochSecond}","Fawaz exchange-api",effective,Instant.now(),null,Currency.entries.associateWith { quotes.get(it.name.lowercase()).toString().toBigDecimal() })
        }
    }
}
