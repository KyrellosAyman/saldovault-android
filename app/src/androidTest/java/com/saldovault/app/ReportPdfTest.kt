package com.saldovault.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReportPdfTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private fun attributes(paper:PrintAttributes.MediaSize)=PrintAttributes.Builder()
        .setMediaSize(paper).setMinMargins(PrintAttributes.Margins(500,750,1000,1250)).build()

    @Test fun requestedPaperOrientationAndPageSubsetAreUsed() {
        for(paper in listOf(PrintAttributes.MediaSize.ISO_A4,PrintAttributes.MediaSize.NA_LETTER.asLandscape())) {
            val arabic=paper.isPortrait
            val lines=List(120) { index->
                if(arabic)"معاملة تجريبية رقم $index · Synthetic EGP 21.50"
                else "Synthetic report line $index · EGP 21.50"
            }
            val report=ReportPdf(context,attributes(paper),lines,arabic,CancellationSignal())
            assertTrue(report.pageCount>1)
            val file=File.createTempFile("saldovault-report-",".pdf",context.cacheDir)
            try {
                val range=PageRange(1,1)
                file.outputStream().use {
                    assertArrayEquals(arrayOf(range),report.write(it,arrayOf(range),CancellationSignal()))
                }
                val descriptor=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
                PdfRenderer(descriptor).use { renderer->
                    assertEquals(1,renderer.pageCount)
                    renderer.openPage(0).use { page->
                        assertEquals(paper.widthMils*72/1000,page.width)
                        assertEquals(paper.heightMils*72/1000,page.height)
                        val bitmap=Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            fun hasInk(x:Int,y:Int)=bitmap.getPixel(x,y) and 0x00FFFFFF != 0x00FFFFFF
                            assertTrue("Report body is blank", (56 until 87).any { y->(36 until page.width-72).any { x->hasInk(x,y) } })
                            assertFalse("Report entered its left margin", (0 until page.height).any { y->(0 until 35).any { x->hasInk(x,y) } })
                        } finally { bitmap.recycle() }
                    }
                }
            } finally { file.delete() }
        }
    }

    @Test fun cancellationBeforeWritingEmitsNoBytes() {
        val signal=CancellationSignal()
        val report=ReportPdf(context,attributes(PrintAttributes.MediaSize.NA_LETTER),listOf("Synthetic"),false,signal)
        signal.cancel()
        val output=ByteArrayOutputStream()
        assertThrows(OperationCanceledException::class.java) { report.write(output,arrayOf(PageRange.ALL_PAGES),signal) }
        assertEquals(0,output.size())
    }
}
