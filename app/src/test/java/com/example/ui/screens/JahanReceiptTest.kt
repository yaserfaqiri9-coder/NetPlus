package com.example.ui.screens

import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JahanReceiptTest {
    @Test fun publicTopupNeverShowsPrivateDebit(){
        val o=com.example.domain.model.Order("id","X","u","p","test","private label",com.example.domain.model.ServiceType.MOBILE_RECHARGE,
            "recipient","",com.example.domain.model.Currency.TOMAN,999123,com.example.domain.model.OrderStatus.COMPLETED,null,"k","",0,0,
            "{\"sender\":\"Fixture\",\"face\":\"50\",\"unit\":\"AFN\"}")
        assertEquals("25 TRY",o.copy(receiptInfo="""{"face":"25","unit":"TRY"}""").faceLabel())
        val fields=o.publicReceipt().fields
        assertTrue(fields.contains("نوع خدمات" to o.productTitle))
        assertTrue(o.copy(serviceType=com.example.domain.model.ServiceType.GAME_TOPUP)
            .publicReceipt().fields.contains("نوع خدمات" to o.productTitle))
        org.junit.Assert.assertTrue(fields.any{it.second.contains("50 افغانی")})
        org.junit.Assert.assertFalse(fields.any{it.second.contains("تومان")||it.second.contains("private label")})
        org.junit.Assert.assertEquals("مبلغ واقعی نامعلوم",o.copy(receiptInfo=null).faceLabel())
    }
    @Test fun customFace105(){
        val o=com.example.domain.model.Order("id","TEST","u","p","آزمایش","",com.example.domain.model.ServiceType.MOBILE_RECHARGE,
            "+93700000000","",com.example.domain.model.Currency.TOMAN,210000,com.example.domain.model.OrderStatus.COMPLETED,null,"k","",0,0,
            """{"sender":"آزمایش","face":"105","unit":"AFN","network":"آزمایش"}""")
        val receipt=o.publicReceipt()
        assertTrue(receipt.fields.any{it.second.contains("105 افغانی")})
        assertFalse(receipt.fields.any{it.second.contains("تومان")})
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val bmp=android.graphics.Bitmap.createBitmap(1190,1684,android.graphics.Bitmap.Config.ARGB_8888)
        renderReceipt(context,receipt){android.graphics.Canvas(bmp).apply{scale(2f,2f)}}
        java.io.File("build/public105.png").outputStream().use{bmp.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        java.io.File("build/public105.pdf").outputStream().use{writeReceipt(context,receipt,it)}
    }
    @Test fun exportPdf() {
        val out=java.io.ByteArrayOutputStream()
        writeReceipt(ApplicationProvider.getApplicationContext(),Receipt("رسید",listOf("شناسه" to "test")),out)
        java.io.File("build/proof25.pdf").writeBytes(out.toByteArray())
        assertTrue(out.toByteArray().takeLast(6).toByteArray().decodeToString().contains("%%EOF"))
        assertEquals("%PDF",out.toByteArray().take(4).toByteArray().decodeToString())
    }
    @Test fun logoAndLongRtlTextPaginate() {
        val pages=mutableListOf<android.graphics.Bitmap>()
        renderReceipt(ApplicationProvider.getApplicationContext(),Receipt("رسید سفارش",listOf(
            "شماره" to "EXAMPLE-001", "وضعیت" to "در حال بررسی", "مبلغ" to "50 افغانی",
            "اطلاعات آزمایشی" to "جهان نت ".repeat(600)))) {
            val bitmap=android.graphics.Bitmap.createBitmap(595,842,android.graphics.Bitmap.Config.ARGB_8888)
            pages.add(bitmap)
            android.graphics.Canvas(bitmap)
        }
        assertTrue(pages.size>1)
        for(page in pages) assertTrue((495..545).any { x -> page.getPixel(x,60)!=android.graphics.Color.WHITE })
        java.io.File("build/receipt-synthetic.png").outputStream().use {
            pages.first().compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
        pages.forEach { it.recycle() }
    }
}
