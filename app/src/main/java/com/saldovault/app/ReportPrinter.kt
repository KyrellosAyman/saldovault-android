package com.saldovault.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.FileOutputStream

/** Print framework owns the destination and PDF bytes. */
internal fun MainActivity.printReport(title:String,lines:List<String>,arabic:Boolean) {
    val manager=getSystemService(Context.PRINT_SERVICE) as PrintManager
    val defaults=PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setMinMargins(PrintAttributes.Margins(500,500,500,500))
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .build()
    manager.print(title,object:PrintDocumentAdapter() {
        private val paint=TextPaint().apply {
            color=Color.BLACK
            textSize=12f
            typeface=Typeface.create("sans-serif",Typeface.NORMAL)
            isAntiAlias=true
        }
        private var attributes:PrintAttributes?=null
        private var pages:List<List<ReportLine>> = emptyList()
        private val failure=if(arabic)"تعذرت طباعة التقرير. حاول مجدداً."else"Report could not be printed. Try again."

        override fun onLayout(old:PrintAttributes?,new:PrintAttributes?,signal:CancellationSignal,callback:LayoutResultCallback,extras:Bundle?) {
            attributes=null
            pages=emptyList()
            try {
                signal.throwIfCanceled()
                val selected=PrintAttributes.Builder()
                    .setMediaSize(new?.mediaSize?:requireNotNull(defaults.mediaSize))
                    .setMinMargins(new?.minMargins?:requireNotNull(defaults.minMargins))
                    .build()
                val pdf=PrintedPdfDocument(this@printReport,selected)
                try {
                    val width=pdf.pageContentRect.width()
                    val height=pdf.pageContentRect.height()-footerHeight
                    require(width>0&&height>0)
                    val result=mutableListOf<List<ReportLine>>()
                    var page=mutableListOf<ReportLine>()
                    var used=0
                    for(text in lines) {
                        signal.throwIfCanceled()
                        val paragraph=text.ifBlank { " " }
                        val layout=StaticLayout.Builder.obtain(paragraph,0,paragraph.length,paint,width)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setTextDirection(if(arabic)TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
                            .setIncludePad(false)
                            .build()
                        for(index in 0 until layout.lineCount) {
                            signal.throwIfCanceled()
                            val line=ReportLine(layout,layout.getLineTop(index),layout.getLineBottom(index),if(index==layout.lineCount-1)paragraphGap else 0)
                            require(line.height<=height)
                            if(used+line.height>height&&page.isNotEmpty()) {
                                result+=page
                                page=mutableListOf()
                                used=0
                            }
                            page+=line
                            used+=line.height+line.gapAfter
                        }
                    }
                    result+=page
                    signal.throwIfCanceled()
                    pages=result
                    attributes=selected
                } finally { pdf.close() }
                callback.onLayoutFinished(PrintDocumentInfo.Builder("SaldoVault-report.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages.size).build(),new!=old)
            } catch(_:OperationCanceledException) {
                callback.onLayoutCancelled()
            } catch(_:Exception) {
                callback.onLayoutFailed(failure)
            }
        }

        override fun onWrite(ranges:Array<out PageRange>,destination:ParcelFileDescriptor,signal:CancellationSignal,callback:WriteResultCallback) {
            try {
                signal.throwIfCanceled()
                val pdf=PrintedPdfDocument(this@printReport,requireNotNull(attributes))
                val written=mutableListOf<PageRange>()
                try {
                    val bounds=pdf.pageContentRect
                    pages.forEachIndexed { index,lines->
                        signal.throwIfCanceled()
                        if(ranges.none { index in it.start..it.end })return@forEachIndexed
                        val page=pdf.startPage(index+1)
                        try {
                            var y=bounds.top
                            for(line in lines) {
                                signal.throwIfCanceled()
                                page.canvas.save()
                                page.canvas.clipRect(bounds.left,y,bounds.right,y+line.height)
                                // Draw each wrapped line with its original paragraph direction and shaping.
                                page.canvas.translate(bounds.left.toFloat(),(y-line.top).toFloat())
                                line.layout.draw(page.canvas)
                                page.canvas.restore()
                                y+=line.height+line.gapAfter
                            }
                            page.canvas.drawText("SaldoVault · ${index+1} / ${pages.size}",bounds.left.toFloat(),(bounds.bottom-3).toFloat(),paint)
                        } finally { pdf.finishPage(page) }
                        written+=PageRange(index,index)
                    }
                    signal.throwIfCanceled()
                    FileOutputStream(destination.fileDescriptor).use { pdf.writeTo(it) }
                } finally { pdf.close() }
                signal.throwIfCanceled()
                callback.onWriteFinished(written.toTypedArray())
            } catch(_:OperationCanceledException) {
                callback.onWriteCancelled()
            } catch(_:Exception) {
                callback.onWriteFailed(failure)
            }
        }
    },defaults)
}

private const val footerHeight=20
private const val paragraphGap=6
private data class ReportLine(val layout:StaticLayout,val top:Int,val bottom:Int,val gapAfter:Int) {
    val height get()=bottom-top
}
