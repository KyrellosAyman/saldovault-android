package com.saldovault.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.FileOutputStream

/** Print framework owns destination and PDF bytes; no unencrypted report file is retained. */
internal fun MainActivity.printReport(title:String,lines:List<String>,arabic:Boolean) {
    val manager=getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print(title,object:PrintDocumentAdapter() {
        private val paint=TextPaint().apply { color=Color.BLACK;textSize=12f;typeface=Typeface.create("sans-serif",Typeface.NORMAL);isAntiAlias=true }
        private var pages:List<List<StaticLayout>> = emptyList()
        private fun layout(text:String)=StaticLayout.Builder.obtain(text,0,text.length,paint,523).setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(if(arabic)TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR).setIncludePad(false).build()
        override fun onLayout(old:PrintAttributes?,new:PrintAttributes?,signal:CancellationSignal,callback:LayoutResultCallback,extras:Bundle?) {
            if(signal.isCanceled){callback.onLayoutCancelled();return}
            val result=mutableListOf<List<StaticLayout>>();var page=mutableListOf<StaticLayout>();var height=0
            lines.forEach { text->
                // Split at actual shaped line boundaries to avoid truncating long Arabic/English notes.
                val full=layout(text.ifBlank { " " })
                for(i in 0 until full.lineCount) {
                    val line=layout(text.ifBlank { " " }.substring(full.getLineStart(i),full.getLineEnd(i)))
                    if(height+line.height+6>748&&page.isNotEmpty()){result+=page;page=mutableListOf();height=0}
                    page+=line;height+=line.height+6
                }
            }
            if(page.isNotEmpty()||result.isEmpty())result+=page
            pages=result;callback.onLayoutFinished(PrintDocumentInfo.Builder("SaldoVault-report.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages.size).build(),true)
        }
        override fun onWrite(ranges:Array<out PageRange>,destination:ParcelFileDescriptor,signal:CancellationSignal,callback:WriteResultCallback) {
            val pdf=PdfDocument();val written=mutableListOf<PageRange>()
            try {
                pages.forEachIndexed { i,layouts->
                    if(signal.isCanceled){callback.onWriteCancelled();return}
                    if(ranges.none { i in it.start..it.end })return@forEachIndexed
                    val page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,i+1).create());var y=36f
                    layouts.forEach { line->page.canvas.save();page.canvas.translate(36f,y);line.draw(page.canvas);page.canvas.restore();y+=line.height+6 }
                    page.canvas.drawText("SaldoVault · ${i+1} / ${pages.size}",36f,814f,paint)
                    pdf.finishPage(page);written+=PageRange(i,i)
                }
                FileOutputStream(destination.fileDescriptor).use { pdf.writeTo(it) }
                if(signal.isCanceled)callback.onWriteCancelled()else callback.onWriteFinished(written.toTypedArray())
            }catch(e:Exception){callback.onWriteFailed(if(arabic)"تعذرت طباعة التقرير. حاول مجدداً."else"Report could not be printed. Try again.")}
            finally { pdf.close() }
        }
    },PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setColorMode(PrintAttributes.COLOR_MODE_COLOR).build())
}
