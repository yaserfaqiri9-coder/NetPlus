package com.example.ui.screens

import android.content.ContentResolver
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

private suspend fun prepareCatalogJpeg(resolver: ContentResolver, uri: Uri): ByteArray =
    com.example.data.remote.prepareUploadImage(resolver,uri,com.example.data.remote.UploadImagePurpose.CATALOG)
