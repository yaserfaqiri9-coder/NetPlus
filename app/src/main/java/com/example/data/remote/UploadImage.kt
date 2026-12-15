package com.example.data.remote

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class UploadImagePurpose(val maxSide: Int, val targetBytes: Int) {
    SELFIE(1600, 200_000), DOCUMENT(2200, 350_000), RECEIPT(2200, 300_000), CATALOG(1000, 100_000)
}

/** Decode a bounded image off Main; preserve EXIF orientation, discard source metadata. */
suspend fun prepareUploadImage(
    resolver: ContentResolver, uri: Uri, purpose: UploadImagePurpose
): ByteArray = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val source = resolver.openInputStream(uri).use { input ->
        requireNotNull(input)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= 12_000_000) { "تصویر بسیار بزرگ است." }
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
    require(bounds.outWidth in 1..16000 && bounds.outHeight in 1..16000 &&
        bounds.outWidth.toLong() * bounds.outHeight <= 25_000_000 &&
        bounds.outMimeType in setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")) {
        "تصویر معتبر و خوانا انتخاب کنید."
    }
    var sample = 1
    // Do not undersample below the intended size; small text needs these pixels.
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= purpose.maxSide) sample *= 2
    var bitmap = requireNotNull(BitmapFactory.decodeByteArray(source, 0, source.size,
        BitmapFactory.Options().apply { inSampleSize = sample }))
    try {
        val orientation = runCatching { ExifInterface(source.inputStream())
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(1)
        val matrix = Matrix().apply {
            when (orientation) {
                2 -> setScale(-1f, 1f); 3 -> setRotate(180f); 4 -> setScale(1f, -1f)
                5 -> { setRotate(90f); postScale(-1f, 1f) }
                6 -> setRotate(90f)
                7 -> { setRotate(270f); postScale(-1f, 1f) }
                8 -> setRotate(270f)
            }
        }
        if (!matrix.isIdentity) {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }
        val scale = minOf(1f, purpose.maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
        if (scale < 1f) {
            val scaled = bitmap.scale((bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1), true)
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }
        // JPEG has no alpha; keep white document backgrounds rather than turning them black.
        if (bitmap.hasAlpha()) {
            val opaque = createBitmap(bitmap.width, bitmap.height)
            val canvas = Canvas(opaque)
            canvas.drawColor(Color.WHITE); canvas.drawBitmap(bitmap, 0f, 0f, null)
            opaque.setHasAlpha(false)
            bitmap.recycle(); bitmap = opaque
        }
        var fallback: ByteArray? = null
        for (quality in intArrayOf(92, 86, 80)) {
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out))
            val result = out.toByteArray()
            if (result.size <= 1_572_864 && (fallback == null || result.size < fallback.size)) fallback = result
            if (result.size <= purpose.targetBytes) return@withContext result
        }
        // Targets are soft: retain readable resolution/quality when the image needs more bytes.
        requireNotNull(fallback) { "تصویر را با حجم کوچک‌تر انتخاب کنید." }
    } finally { bitmap.recycle() }
}
