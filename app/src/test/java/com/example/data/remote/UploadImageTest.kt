package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UploadImageTest {
    @Test fun documentKeepsOrientationAndRemovesMetadataWhileReadingOffMain() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bitmap = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint().apply { color = android.graphics.Color.BLACK; textSize = 60f }
        for (y in 100..1500 step 100) canvas.drawText("SYNTHETIC 1234567890", 100f, y.toFloat(), paint)
        val file = File.createTempFile("synthetic-image-", ".jpg", context.cacheDir)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
            bitmap.recycle()
            ExifInterface(file).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "SYNTHETIC PRIVATE METADATA")
                setLatLong(34.5, 69.1)
                saveAttributes()
            }
            val uri = Uri.parse("content://synthetic-only/document")
            val readOffMain = AtomicBoolean(false)
            val input = object : FilterInputStream(ByteArrayInputStream(file.readBytes())) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    check(Looper.myLooper() != Looper.getMainLooper())
                    readOffMain.set(true)
                    return super.read(b, off, len)
                }
            }
            org.robolectric.Shadows.shadowOf(context.contentResolver).registerInputStream(uri, input)
            val output = prepareUploadImage(context.contentResolver, uri, UploadImagePurpose.DOCUMENT)
            assertTrue(readOffMain.get())
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(output, 0, output.size, bounds)
            assertEquals("image/jpeg", bounds.outMimeType)
            assertTrue(bounds.outHeight > bounds.outWidth)
            assertTrue(maxOf(bounds.outWidth, bounds.outHeight) <= UploadImagePurpose.DOCUMENT.maxSide)
            assertTrue(output.size in 1..1_572_864)
            val exif = ExifInterface(output.inputStream())
            assertNull(exif.latLong)
            assertNull(exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION))
            assertTrue(exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) in listOf(0, 1))
        } finally { file.delete() }
    }

    @Test fun sourceByteLimitStopsAnOversizedStreamBeforeDecode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = Uri.parse("content://synthetic-only/oversized")
        org.robolectric.Shadows.shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(ByteArray(12_000_001)))
        try {
            prepareUploadImage(context.contentResolver, uri, UploadImagePurpose.SELFIE)
            fail("oversized image accepted")
        } catch (_: IllegalArgumentException) { }
    }
}
