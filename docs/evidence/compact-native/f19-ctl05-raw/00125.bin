package com.saldovault.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.saldovault.core.FinancialParser
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** Re-encoding removes source metadata. Only bounded 256 px PNGs enter the encrypted vault. */
object CategoryAssets {
    const val MAX_INPUT=4*1024*1024
    const val MAX_STORED=300*1024
    private fun key(bytes:ByteArray)="asset:"+MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) }
    fun prepare(input:ByteArray):DocumentRow {
        require(input.size in 1..MAX_INPUT) { "Choose an image smaller than 4 MB" }
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeByteArray(input,0,input.size,bounds)
        require(bounds.outWidth in 1..16000&&bounds.outHeight in 1..16000&&bounds.outMimeType in setOf("image/png","image/webp","image/jpeg")) { "Choose a PNG, WebP or JPEG image" }
        var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>512)sample*=2
        val decoded=requireNotNull(BitmapFactory.decodeByteArray(input,0,input.size,BitmapFactory.Options().apply { inSampleSize=sample })) { "Image could not be decoded" }
        val side=minOf(decoded.width,decoded.height)
        val crop=Bitmap.createBitmap(decoded,(decoded.width-side)/2,(decoded.height-side)/2,side,side)
        val resized=Bitmap.createScaledBitmap(crop,256,256,true)
        val bytes=try { ByteArrayOutputStream().use { out->check(resized.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray() } }
        finally { listOf(decoded,crop,resized).distinct().forEach { it.recycle() } }
        require(bytes.size<=MAX_STORED)
        return DocumentRow(key(bytes),"categoryasset",Base64.encodeToString(bytes,Base64.NO_WRAP))
    }
    fun bytes(row:DocumentRow):ByteArray {
        require(row.kind=="categoryasset"&&row.payload.length<=MAX_STORED*4/3+8)
        return Base64.decode(row.payload,Base64.NO_WRAP).also { require(it.size in 1..MAX_STORED&&key(it)==row.id) }
    }
    fun validate(row:DocumentRow) {
        val bytes=bytes(row)
        require(bytes.take(8).toByteArray().contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10))) { "Personal icon must be a PNG" }
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true };BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        require(bounds.outWidth==256&&bounds.outHeight==256&&bounds.outMimeType=="image/png") { "Invalid personal icon dimensions" }
    }
}
