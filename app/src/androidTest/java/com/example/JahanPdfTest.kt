package com.example

import com.example.ui.screens.*
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class JahanPdfTest {
    @Test fun galleryAndPdfSeparatePrivateDebit() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val order=com.example.domain.model.Order("synthetic","JN-LAB-33","u","p","آزمون","",com.example.domain.model.ServiceType.MOBILE_RECHARGE,
            "+93700000000","",com.example.domain.model.Currency.TOMAN,210000,com.example.domain.model.OrderStatus.COMPLETED,null,"synthetic","",1797680000000L,1797680060000L,
            """{"sender":"ثبت آزمایشی","customer":"مشتری آزمایشی","for_other":true,"face":"105","unit":"AFN","network":"آزمایش"}""")
        val receipt=order.publicReceipt()
        if(android.os.Build.VERSION.SDK_INT>=29){
            val download=exportReceiptPdf(context,receipt,false)
            try {
                context.contentResolver.openFileDescriptor(download,"r")!!.use { fd ->
                    android.graphics.pdf.PdfRenderer(fd).use { assertEquals(1,it.pageCount) }
                }
            }finally{context.contentResolver.delete(download,null,null)}
        }
        val share=exportReceiptPdf(context,receipt,true)
        assertEquals("content",share.scheme)
        context.contentResolver.openInputStream(share)!!.use { assertEquals("%PDF-",it.readBytes().take(5).toByteArray().decodeToString()) }
        assertTrue(receipt.fields.any{it.second.contains("105 افغانی")})
        assertFalse(receipt.fields.any{it.second.contains("تومان")||it.second.contains("210000")})
        assertTrue(receipt.fields.contains("نام مشتری" to "مشتری آزمایشی"))
        assertTrue(receipt.fields.contains("ثبت‌کننده" to "ثبت آزمایشی"))
        assertTrue(order.copy(receiptInfo=null).publicReceipt().fields.none{it.first=="نام مشتری" && it.second.isNotBlank()})
        assertTrue(receipt.fields.contains("نوع خدمات" to order.productTitle))
        val uri=saveReceiptImage(context,receipt)
        try {
            assertEquals("image/png",context.contentResolver.getType(uri))
            if(android.os.Build.VERSION.SDK_INT>=29){
                context.contentResolver.query(uri,arrayOf("relative_path","is_pending"),null,null,null)!!.use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Pictures/JahanNet",cursor.getString(0).trimEnd('/'))
                    assertEquals(0,cursor.getInt(1))
                }
            }
            val png=context.contentResolver.openInputStream(uri)!!.use{android.graphics.BitmapFactory.decodeStream(it)}
            assertEquals(1190,png.width)
            assertTrue(png.height>=1684)
            val file=java.io.File(context.cacheDir,"lab-receipt.pdf")
            file.outputStream().use{writeReceipt(context,receipt,it)}
            val fd=android.os.ParcelFileDescriptor.open(file,android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            android.graphics.pdf.PdfRenderer(fd).use{pdf->
                assertEquals(1,pdf.pageCount)
                pdf.openPage(0).use{page->
                    val rendered=android.graphics.Bitmap.createBitmap(png.width,png.height,android.graphics.Bitmap.Config.ARGB_8888)
                    page.render(rendered,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    assertTrue((0 until rendered.width step 4).any{x->(280 until 1300 step 4).any{y->rendered.getPixel(x,y)!=android.graphics.Color.WHITE}})
                }
            }
            if(context.packageName.endsWith(".staging")) {
                val dir=java.io.File(context.getExternalFilesDir(null),"v31").apply { mkdirs() }
                file.copyTo(java.io.File(dir,"receipt.pdf"),true)
                java.io.File(dir,"receipt.png").outputStream().use { png.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
            }
            file.delete()
        } finally {context.contentResolver.delete(uri,null,null)}
    }
    @Test fun realAndroidPdf() {
        val out=ByteArrayOutputStream()
        writeReceipt(ApplicationProvider.getApplicationContext(),Receipt("رسید",listOf("مبلغ" to "50 افغانی")),out)
        assertTrue(out.size()>1000)
        assertEquals("%PDF-",out.toByteArray().take(5).toByteArray().decodeToString())
    }
}
