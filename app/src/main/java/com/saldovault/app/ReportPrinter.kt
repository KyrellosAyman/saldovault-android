package com.saldovault.app

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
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
import java.io.OutputStream

/** Print framework owns the destination and PDF bytes. */
internal fun MainActivity.printReport(title:String,lines:List<String>,arabic:Boolean) {
    val manager=getSystemService(Context.PRINT_SERVICE) as PrintManager
    val defaults=PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setMinMargins(PrintAttributes.Margins(500,500,500,500))
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .build()
    manager.print(title,object:PrintDocumentAdapter() {
        private var report:ReportPdf?=null
        private val failure=if(arabic)"تعذرت طباعة التقرير. حاول مجدداً."else"Report could not be printed. Try again."

        override fun onLayout(old:PrintAttributes?,new:PrintAttributes?,signal:CancellationSignal,callback:LayoutResultCallback,extras:Bundle?) {
            report=null
            try {
                val selected=PrintAttributes.Builder()
                    .setMediaSize(new?.mediaSize?:requireNotNull(defaults.mediaSize))
                    .setMinMargins(new?.minMargins?:requireNotNull(defaults.minMargins))
                    .build()
                val layout=ReportPdf(this@printReport,selected,lines,arabic,signal)
                report=layout
                callback.onLayoutFinished(PrintDocumentInfo.Builder("SaldoVault-report.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(layout.pageCount).build(),new!=old)
            } catch(_:OperationCanceledException) {
                callback.onLayoutCancelled()
            } catch(_:Exception) {
                callback.onLayoutFailed(failure)
            }
        }

        override fun onWrite(ranges:Array<out PageRange>,destination:ParcelFileDescriptor,signal:CancellationSignal,callback:WriteResultCallback) {
            try {
                val written=FileOutputStream(destination.fileDescriptor).use { requireNotNull(report).write(it,ranges,signal) }
                signal.throwIfCanceled()
                callback.onWriteFinished(written)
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

internal class ReportPdf(context:Context,attributes:PrintAttributes,lines:List<String>,arabic:Boolean,signal:CancellationSignal) {
    private val paint=TextPaint().apply {
        color=Color.BLACK
        textSize=12f
        typeface=Typeface.create("sans-serif",Typeface.NORMAL)
        isAntiAlias=true
    }
    private val size:Pair<Int,Int>
    private val bounds:Rect
    private val pages:List<List<ReportLine>>
    val pageCount get()=pages.size

    init {
        signal.throwIfCanceled()
        val pageMetrics=PrintedPdfDocument(context,attributes)
        try {
            size=pageMetrics.pageWidth to pageMetrics.pageHeight
            bounds=Rect(pageMetrics.pageContentRect)
        } finally { pageMetrics.close() }
        val width=bounds.width()
        val height=bounds.height()-footerHeight
        require(width>0&&height>0)
        val result=mutableListOf<List<ReportLine>>()
        var page=mutableListOf<ReportLine>()
        var used=0
        val direction=if(arabic)TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
        for(text in lines) {
            signal.throwIfCanceled()
            val paragraph=text.ifBlank { " " }
            val layout=StaticLayout.Builder.obtain(paragraph,0,paragraph.length,paint,width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(direction)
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
    }

    fun write(output:OutputStream,ranges:Array<out PageRange>,signal:CancellationSignal):Array<PageRange> {
        signal.throwIfCanceled()
        val pdf=PdfDocument()
        val written=mutableListOf<PageRange>()
        try {
            pages.forEachIndexed { index,lines->
                signal.throwIfCanceled()
                if(ranges.none { index in it.start..it.end })return@forEachIndexed
                // Use a full-page canvas and place the margins explicitly.
                val page=pdf.startPage(PdfDocument.PageInfo.Builder(size.first,size.second,index+1).create())
                try {
                    var y=bounds.top
                    for(line in lines) {
                        signal.throwIfCanceled()
                        page.canvas.save()
                        try {
                            page.canvas.clipRect(bounds.left,y,bounds.right,y+line.height)
                            page.canvas.translate(bounds.left.toFloat(),(y-line.top).toFloat())
                            line.layout.draw(page.canvas)
                        } finally { page.canvas.restore() }
                        y+=line.height+line.gapAfter
                    }
                    page.canvas.drawText("SaldoVault · ${index+1} / ${pages.size}",bounds.left.toFloat(),(bounds.bottom-3).toFloat(),paint)
                } finally { pdf.finishPage(page) }
                written+=PageRange(index,index)
            }
            signal.throwIfCanceled()
            pdf.writeTo(output)
        } finally { pdf.close() }
        return written.toTypedArray()
    }

    private data class ReportLine(val layout:StaticLayout,val top:Int,val bottom:Int,val gapAfter:Int) {
        val height get()=bottom-top
    }
}
