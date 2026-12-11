package com.example.ui.screens

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.data.remote.JahanConfig
import com.example.data.remote.uploadCatalogArtwork
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
internal fun CatalogMediaPicker(enabled: Boolean, onBusy: (Boolean) -> Unit, onSelected: (String) -> Unit) {
    if (!JahanConfig.isConfigured) return
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true
            onBusy(true)
            error = false
            try {
                val bytes = withContext(Dispatchers.IO) { prepareCatalogJpeg(resolver, uri) }
                onSelected(uploadCatalogArtwork(bytes))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
                onBusy(false)
            }
        }
    }
    Column {
        Text("فقط تصویر مجاز فروشگاه؛ عکس بارگذاری‌شده عمومی است.", style = ArianaTypography.Caption)
        OutlinedButton(enabled = enabled && !busy, onClick = { picker.launch("image/*") }) {
            Text(if (busy) "در حال فرستادن تصویر…" else "انتخاب و بارگذاری عکس")
        }
        if (error) Text("تصویر بارگذاری نشد. یک عکس کوچک‌تر انتخاب کنید.", color = ArianaColors.Error)
    }
}

private fun prepareCatalogJpeg(resolver: ContentResolver, uri: Uri): ByteArray {
    require(uri.scheme == "content")
    val bytes = resolver.openInputStream(uri).use { input ->
        requireNotNull(input)
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16_384)
        while (true) {
            val count = input.read(chunk)
            if (count < 0) break
            require(out.size() + count <= 10_000_000)
            out.write(chunk, 0, count)
        }
        out.toByteArray()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth in 1..16_384 && bounds.outHeight in 1..16_384 &&
        bounds.outMimeType in setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"))
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts))
    try {
        for (quality in listOf(88, 75, 60, 45)) {
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out))
            if (out.size() <= 768_000) return out.toByteArray()
        }
        error("Image does not fit")
    } finally {
        bitmap.recycle()
    }
}
