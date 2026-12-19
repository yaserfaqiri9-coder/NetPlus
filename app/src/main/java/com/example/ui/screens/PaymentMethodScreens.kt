package com.example.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.remote.PaymentMethodDraft
import com.example.data.remote.PaymentMethodDto
import com.example.data.remote.PaymentMethodsRemote
import com.example.data.repository.BackendMode
import com.example.domain.model.Currency
import com.example.domain.model.UserRole
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.AppHeader
import com.example.ui.components.AppTextField
import com.example.ui.components.ErrorState
import com.example.ui.components.OfflineIndicator
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReceiptAttachmentPicker
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

internal data class PaymentMethodsState(
    val rows: List<PaymentMethodDto> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false
)

@Composable
internal fun rememberPaymentMethods(
    accountId: String,
    currency: String?,
    available: Boolean,
    refreshKey: Int,
    remote: PaymentMethodsRemote
): PaymentMethodsState {
    var current by remember(accountId, currency, available, refreshKey) {
        mutableStateOf(PaymentMethodsState(loading = available))
    }
    LaunchedEffect(accountId, currency, available, refreshKey, remote) {
        if (!available) return@LaunchedEffect
        current = try {
            PaymentMethodsState(rows = remote.list(accountId, currency))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PaymentMethodsState(failed = true)
        }
    }
    return current
}

internal fun selectedPaymentMethod(
    rows: List<PaymentMethodDto>, key: String?, currency: String
): PaymentMethodDto? = rows.firstOrNull {
    it.selectionKey == key && it.currency == currency && it.isActive && it.archivedAt == null
}

@Composable
internal fun CustomerPaymentMethodPicker(
    userId: String,
    state: PaymentMethodsState,
    selected: PaymentMethodDto?,
    online: Boolean,
    onChoose: (String) -> Unit,
    onRefresh: () -> Unit,
    remote: PaymentMethodsRemote
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("انتخاب روش پرداخت", style = ArianaTypography.SectionHeading)
        when {
            !online -> Text("برای دریافت روش‌های پرداخت، انترنت را وصل کنید.", style = ArianaTypography.Secondary)
            state.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            state.failed -> ErrorState("روش‌های پرداخت دریافت نشد. دوباره بررسی کنید.")
            state.rows.isEmpty() -> Text("برای ارز حساب شما روش پرداخت فعالی نیست؛ فعلاً پول نفرستید.", style = ArianaTypography.Secondary)
            else -> state.rows.forEach { method ->
                val highlighted = selected?.selectionKey == method.selectionKey
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected = highlighted, role = Role.RadioButton, onClick = { onChoose(method.selectionKey) })
                        .testTag("payment_method_${method.id}"),
                    shape = RoundedCornerShape(16.dp),
                    color = if (highlighted) ArianaColors.PrimaryBlueSoft else ArianaColors.Surface,
                    border = BorderStroke(1.dp, if (highlighted) ArianaColors.PrimaryBlue else ArianaColors.Border)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = highlighted, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(method.name, style = ArianaTypography.CardTitle)
                        }
                        if (highlighted) {
                            Text("نام صاحب حساب: ${method.accountHolder}", style = ArianaTypography.Secondary)
                            Text("شماره حساب: ${method.accountNumber}", style = ArianaTypography.BodyMedium)
                            if (method.instructions.isNotBlank()) Text(method.instructions, style = ArianaTypography.Secondary)
                            PrivatePaymentImage(userId, method.imagePath, remote)
                        }
                    }
                }
            }
        }
        if (online && !state.loading) TextButton(onClick = onRefresh) { Text("تازه‌سازی روش‌های پرداخت") }
    }
}

@Composable
fun AdminPaymentMethodsScreen(state: ArianaAppUiState, onBack: () -> Unit) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val permitted = user?.role == UserRole.ADMIN && user.isActive && state.backendMode == BackendMode.LiveSupabase
    val remote = remember { PaymentMethodsRemote() }
    var refresh by remember { mutableIntStateOf(0) }
    var add by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<PaymentMethodDto?>(null) }
    var archive by remember { mutableStateOf<PaymentMethodDto?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val userId = user?.id.orEmpty()
    var query by rememberSaveable(userId) { mutableStateOf("") }
    val load = rememberPaymentMethods(userId, null, permitted && state.isOnline, refresh, remote)

    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding().navigationBarsPadding()) {
        AdminPanelHeader("روش‌های پرداخت", onBack)
        if (!permitted) {
            Box(Modifier.padding(16.dp)) { ErrorState("دسترسی مدیریت روش‌های پرداخت لازم است.") }
            return
        }
        if (!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                PrimaryButton(
                    text = "افزودن روش پرداخت",
                    enabled = state.isOnline && !load.failed && !load.loading && !busy,
                    onClick = { failure = null; add = true },
                    testTag = "add_payment_method"
                )
            }
            if (load.loading || busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (load.failed) item {
                ErrorState("فهرست روش‌ها دریافت نشد. اتصال و دسترسی مدیر را بررسی کنید.")
                TextButton(onClick = { refresh++ }) { Text("تلاش دوباره") }
            }
            failure?.let { err -> item { ErrorState(err) } }
            if (!load.loading && !load.failed && state.isOnline && load.rows.isEmpty()) item {
                Text("هنوز هیچ روش پرداختی ثبت نشده است.", style = ArianaTypography.Secondary)
            }
            if (load.rows.isNotEmpty()) item {
                AppTextField(query, { query = it.take(100) }, "", "جستجوی روش پرداخت")
            }
            val shown = load.rows.filter { method ->
                listOf(method.name, method.accountNumber, method.accountHolder, method.currency)
                    .any { it.contains(query.trim(), ignoreCase = true) }
            }
            if (shown.isEmpty() && query.isNotBlank()) item { Text("روش پرداختی پیدا نشد.", style = ArianaTypography.Secondary) }
            items(shown, key = { it.id }) { method ->
                AdminPanelGroup {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.CreditCard, null, Modifier.size(36.dp)
                            .background(PanelBlue.copy(alpha = .07f), RoundedCornerShape(12.dp)).padding(8.dp), tint = PanelBlue)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(method.name, style = ArianaTypography.CardTitle)
                            val status = when {
                                method.archivedAt != null -> "بایگانی‌شده"
                                method.isActive -> "فعال"
                                else -> "غیرفعال"
                            }
                            Text("${method.currency} · $status", style = ArianaTypography.Secondary)
                        }
                        if (method.archivedAt == null) {
                            IconButton(enabled = state.isOnline && !busy, onClick = { failure = null; edit = method }) {
                                Icon(Icons.Outlined.Edit, "ویرایش " + method.name, tint = PanelBlue)
                            }
                            IconButton(enabled = state.isOnline && !busy, onClick = { failure = null; archive = method }) {
                                Icon(Icons.Outlined.Archive, "بایگانی " + method.name, tint = ArianaColors.TextMuted)
                            }
                        }
                    }
                    Text("${method.accountHolder} · ${method.accountNumber}", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = ArianaTypography.Secondary)
                }
            }
            if (!state.settings.receiptUploadEnabled) item {
                Text("پیوست رسید را می‌توانید در تنظیمات عمومی فعال کنید.", style = ArianaTypography.Caption)
            }
        }
    }

    if (add || edit != null) key(edit?.id ?: "new_payment_method") {
        PaymentMethodEditor(
            userId = userId,
            old = edit,
            online = state.isOnline,
            remote = remote,
            onDismiss = { add = false; edit = null },
            onSaved = { add = false; edit = null; refresh++ }
        )
    }
    archive?.let { method ->
        AlertDialog(
            onDismissRequest = { if (!busy) archive = null },
            title = { Text("بایگانی ${method.name}") },
            text = { Text("این روش برای درخواست‌های جدید نمایش داده نمی‌شود؛ معلومات درخواست‌های قبلی حفظ می‌شود.") },
            confirmButton = {
                TextButton(enabled = !busy && state.isOnline, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            remote.archive(userId, method)
                            archive = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            archive = null
                            failure = "بایگانی تأیید نشد. فهرست را بررسی کنید."
                        } finally {
                            busy = false
                            refresh++
                        }
                    }
                }) { Text("بایگانی") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { archive = null }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun PaymentMethodEditor(
    userId: String,
    old: PaymentMethodDto?,
    online: Boolean,
    remote: PaymentMethodsRemote,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var account by remember { mutableStateOf(old?.accountNumber.orEmpty()) }
    var holder by remember { mutableStateOf(old?.accountHolder.orEmpty()) }
    var instructions by remember { mutableStateOf(old?.instructions.orEmpty()) }
    var currency by remember { mutableStateOf(old?.currency ?: Currency.AFN.code) }
    var order by remember { mutableStateOf(old?.sortOrder?.toString() ?: "0") }
    var isActive by remember { mutableStateOf(old?.isActive ?: false) }
    var imagePath by remember { mutableStateOf(old?.imagePath) }
    var imageUri by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf(false) }
    val draft = PaymentMethodDraft(name, account, holder, instructions, imagePath, currency, isActive, order.toIntOrNull() ?: -1)
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (review) "بررسی روش پرداخت" else if (old == null) "روش پرداخت جدید" else "ویرایش روش پرداخت") },
        text = {
            Column(Modifier.heightIn(max = 490.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (review) {
                    AdminRow("نام روش", name)
                    AdminRow("صاحب حساب", holder)
                    AdminRow("شماره حساب", account)
                    AdminRow("ارز", currency)
                    AdminRow("وضعیت", if (isActive) "فعال" else "غیرفعال")
                    if (isActive) Text("این روش در دسترس مشتریان قرار می‌گیرد.", style = ArianaTypography.Secondary)
                    if (instructions.isNotBlank()) Text(instructions, style = ArianaTypography.BodyMedium)
                } else {
                Text("فقط حساب رسمی تأییدشده را وارد کنید. رمز حساب یا کد یک‌بارمصرف را ننویسید.", style = ArianaTypography.Secondary)
                AppTextField(value = name, onValueChange = { if (!busy) name = it.take(100) }, label = "نام روش")
                AppTextField(value = account, onValueChange = { if (!busy) account = it.take(120) }, label = "شماره حساب")
                AppTextField(value = holder, onValueChange = { if (!busy) holder = it.take(120) }, label = "نام صاحب حساب")
                AppTextField(value = instructions, onValueChange = { if (!busy) instructions = it.take(1500) }, label = "توضیحات", singleLine = false)
                Text("واحد پول", style = ArianaTypography.CardTitle)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Currency.entries.forEach { item ->
                        FilterChip(selected = currency == item.code, onClick = { currency = item.code },
                            enabled = !busy, label = { Text(item.symbolLabel) })
                    }
                }
                AppTextField(value = order, onValueChange = { if (!busy) order = it.filter(Char::isDigit).take(5) }, label = "ترتیب نمایش (۰ تا ۱۰۰۰۰)")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(checked = isActive, onCheckedChange = { isActive = it }, enabled = !busy)
                    Text("روش پرداخت فعال", modifier = Modifier.padding(top = 12.dp))
                }
                Text("تصویر روش پرداخت (اختیاری، حداکثر ۲ مگابایت)", style = ArianaTypography.Secondary)
                if (!busy) ReceiptAttachmentPicker(selectedUri = imageUri, onUriSelected = { imageUri = it }, subjectLabel = "روش پرداخت")
                if (imageUri == null) PrivatePaymentImage(userId, imagePath, remote)
                if (imagePath != null || imageUri != null)
                    TextButton(enabled = !busy, onClick = { imagePath = null; imageUri = null }) { Text("برداشتن تصویر از این روش") }
                }
                error?.let { ErrorState(it) }
            }
        },
        confirmButton = {
            TextButton(enabled = online && !busy && draft.isValid, onClick = {
                if (!review) { review = true; return@TextButton }
                if (busy) return@TextButton
                busy = true
                error = null
                scope.launch {
                    try {
                        val snapshotUri = imageUri
                        if (snapshotUri != null) {
                            val media = readPaymentImage(context, snapshotUri)
                            val objectPath = "payment/${UUID.randomUUID()}.${media.extension}"
                            remote.uploadImage(userId, objectPath, media.bytes, media.mime)
                            imagePath = objectPath
                            imageUri = null
                        }
                        remote.save(userId, old, draft.copy(imagePath = imagePath))
                        onSaved()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: InvalidPaymentImage) {
                        error = e.message
                    } catch (_: Exception) {
                        error = "ذخیره تأیید نشد. اگر روش تغییر کرده، از فهرست دوباره باز کنید."
                    } finally {
                        busy = false
                    }
                }
            }, modifier = Modifier.testTag(if (review) "save_payment_method" else "review_payment_method")) {
                Text(if (busy) "در حال ذخیره…" else if (review) "تأیید و ذخیره" else "بررسی")
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { if (review) review = false else onDismiss() }) {
            Text(if (review) "بازگشت" else "بستن")
        } }
    )
}

@Composable
internal fun DepositMethodDetailsDialog(userId: String, depositId: String, onDismiss: () -> Unit) {
    val remote = remember { PaymentMethodsRemote() }
    val result by produceState<Result<com.example.data.remote.DepositPaymentMethodSnapshot?>?>(null, userId, depositId) {
        value = try {
            Result.success(remote.snapshot(userId, depositId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("روش پرداخت هنگام ثبت درخواست") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val snapshot = result?.getOrNull()
                when {
                    result == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    result?.isFailure == true -> ErrorState("معلومات درخواست دریافت نشد.")
                    snapshot == null -> Text("برای این درخواست قدیمی، روش پرداخت ذخیره نشده است.")
                    else -> {
                        Text("${snapshot.name} • ${snapshot.currency}", style = ArianaTypography.CardTitle)
                        Text("نام صاحب حساب: ${snapshot.accountHolder}")
                        Text("شماره حساب: ${snapshot.accountNumber}")
                        if (snapshot.instructions.isNotBlank()) Text(snapshot.instructions)
                        PrivatePaymentImage(userId, snapshot.imagePath, remote)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}

@Composable
private fun PrivatePaymentImage(userId: String, imagePath: String?, remote: PaymentMethodsRemote) {
    if (imagePath == null) return
    var loading by remember(userId, imagePath) { mutableStateOf(true) }
    var image by remember(userId, imagePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(userId, imagePath, remote) {
        try {
            val bytes = remote.downloadImage(userId, imagePath)
            image = withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val longest = maxOf(bounds.outWidth, bounds.outHeight)
                require(longest in 1..16000)
                val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, (longest + 799) / 800) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            image = null
        } finally {
            loading = false
        }
    }
    val ready = image
    if (ready != null) Image(ready, "تصویر روش پرداخت", Modifier.fillMaxWidth().heightIn(max = 200.dp), contentScale = ContentScale.Fit)
    else if (!loading) Text("تصویر در دسترس نیست.", style = ArianaTypography.Caption)
}

private data class PaymentImageInput(val bytes: ByteArray, val mime: String, val extension: String)
private class InvalidPaymentImage(text: String) : IllegalArgumentException(text)

private suspend fun readPaymentImage(context: Context, rawUri: String): PaymentImageInput {
    try {
        val bytes=com.example.data.remote.prepareUploadImage(context.contentResolver,Uri.parse(rawUri),
            com.example.data.remote.UploadImagePurpose.DOCUMENT)
        return PaymentImageInput(bytes,"image/jpeg","jpg")
    } catch(e: CancellationException) {
        throw e
    } catch(e: IllegalArgumentException) {
        throw InvalidPaymentImage(e.message ?: "تصویر معتبر و خوانا انتخاب کنید.")
    }
}
