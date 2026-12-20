package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.unit.sp
import com.example.data.remote.PaymentMethodsRemote
import com.example.data.repository.BackendMode
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography

@Composable
fun OrdersScreen(
    state: ArianaAppUiState,
    onOpenOrderDetails: (String) -> Unit
) {
    val filterLabels = listOf("همه", "در جریان", "تکمیل", "لغو")
    var selectedFilter by rememberSaveable { mutableIntStateOf(0) }
    var searchFilter by rememberSaveable { mutableStateOf("") }


    val cachedOrders = remember(state.userOrders, selectedFilter, searchFilter) {
        state.userOrders.filter { order ->
            val statusMatches = when (selectedFilter) {
                1 -> order.status == OrderStatus.PROCESSING || order.status == OrderStatus.PENDING
                2 -> order.status == OrderStatus.COMPLETED
                3 -> order.status == OrderStatus.CANCELLED
                else -> true
            }
            val queryMatches = searchFilter.isBlank() ||
                order.orderNumber.contains(searchFilter, true) ||
                order.packageLabel.contains(searchFilter, true) ||
                order.productTitle.contains(searchFilter, true) ||
                order.recipientId.contains(searchFilter, true)
            statusMatches && queryMatches
        }
    }

    val owner=(state.authState as? AuthUiState.Authenticated)?.user?.id.orEmpty()
    val params=mapOf("user_id" to owner,"q" to searchFilter,"status" to when(selectedFilter){1->"open";2->"completed";3->"cancelled";else->""})
    val page=rememberBusinessWindow(state,Pair("orders",params),cachedOrders) { source,cursor->source.orders(params,cursor) }
    val filteredOrders = page.rows.filter { it.userId == owner }
    Page("سفارش‌ها") {
        var choose by remember { mutableStateOf(false) }
        var searchOpen by rememberSaveable { mutableStateOf(false) }
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        Box(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(9.dp))
                .background(SoftField).border(1.dp,LineColor,RoundedCornerShape(9.dp))
                .clickable { choose = true }.padding(horizontal = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                CustomerLabel(filterLabels[selectedFilter])
                CustomerLabel("▾")
            }
            DropdownMenu(choose, { choose = false }) {
                filterLabels.forEachIndexed { index, label ->
                    DropdownMenuItem(text = { CustomerLabel(label) }, onClick = { selectedFilter = index; choose = false })
                }
                DropdownMenuItem(text = { CustomerLabel("جستجوی سفارش") }, onClick = { searchOpen = true; choose = false })
            }
        }
        if (searchOpen || searchFilter.isNotBlank()) Entry(searchFilter,
            { searchFilter = AfghanPhoneUtils.toAsciiDigits(it.take(100)) }, "شماره سفارش، محصول یا گیرنده", tag = "orders_filter_button")
        filteredOrders.forEach { order ->
            val (ink, badge) = when (order.status) {
                OrderStatus.COMPLETED -> ArianaColors.Success to ArianaColors.SuccessSoft
                OrderStatus.CANCELLED -> ArianaColors.Error to ArianaColors.ErrorSoft
                else -> ArianaColors.Pending to ArianaColors.PendingSoft
            }
            Column(Modifier.padding(bottom = 9.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(Color.White).border(1.dp, LineColor, RoundedCornerShape(10.dp))
                .clickable { onOpenOrderDetails(order.id) }.padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CustomerLabel("#" + order.orderNumber, Modifier.weight(1f), bold = true)
                    CustomerLabel(if (order.status == OrderStatus.PROCESSING) "در جریان" else order.status.persianLabel,
                        Modifier.background(badge, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        size = 13, bold = true, color = ink)
                }
                InfoLine(order.productTitle, order.recipientId, inline = true)
                order.receiptField("customer")?.let { InfoLine("نام مشتری",it,true) }
                order.receiptField("network")?.let { InfoLine("شبکه",it,true) }
                InfoLine(customerDate(order.createdAtEpochMs), moneyCode(order.priceMinor,order.currency), true)
            }
        }
        CustomerPageControls(page)
        if (filteredOrders.isEmpty() && !page.loading && page.error == null) {
            CustomerLabel("سفارشی پیدا نشد")
            if (selectedFilter != 0 || searchFilter.isNotBlank())
                TextButton(onClick = { selectedFilter = 0; searchFilter = "" }) { CustomerLabel("نمایش همه سفارش‌ها") }
        }
    }
}

@Composable
fun OrderDetailsScreen(
    state: ArianaAppUiState,
    order: Order?,
    history: List<OrderStatusHistoryItem>,
    onBack: () -> Unit
) {
    Page("جزئیات سفارش", onBack) {
        if (order == null) {
            LoadingState()
            return@Page
        }
        val historyPage = rememberBusinessWindow(state, Pair("order-history", order.id), history) { source, cursor ->
            source.history(mapOf("order_id" to order.id), cursor)
        }
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        Paper {
            InfoLine("شمارهٔ سفارش", "#" + order.orderNumber, inline = true)
            order.receiptField("customer")?.let { InfoLine("نام مشتری",it,true) }
            order.receiptField("sender")?.let { InfoLine("ثبت‌کننده",it,true) }
            order.receiptField("network")?.let { InfoLine("شبکه",it,true) }
            InfoLine("گیرنده", order.recipientId, inline = true)
            if (order.serviceType == ServiceType.MOBILE_RECHARGE && order.receiptInfo != null)
                InfoLine("مبلغ شارژ",order.faceLabel().replace(" افغانی"," AFN"), true)
            else InfoLine("مبلغ سفارش",moneyCode(order.priceMinor,order.currency),true)
            InfoLine("تاریخ",customerDate(order.createdAtEpochMs), inline = true)
        }
        var details by rememberSaveable(order.id) { mutableStateOf(false) }
        TextButton(onClick = { details = !details }) { CustomerLabel(order.status.persianLabel + " · جزئیات و رسید",color = LinkBlue) }
        if (details) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GameThumbnail(
                        imageKey = order.imageKey,
                        title = order.productTitle,
                        modifier = Modifier.size(62.dp).clip(RoundedCornerShape(15.dp))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(order.productTitle, style = ArianaTypography.SectionHeading)
                        if (order.packageLabel != order.productTitle) Text(order.packageLabel, style = ArianaTypography.Secondary)
                        Spacer(Modifier.height(4.dp))
                        StatusIndicator(status = order.status)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OrderReceipt(order)
                    DetailRow("شماره سفارش", order.orderNumber)
                    DetailRow("نوع خدمات", order.serviceType.persianLabel)
                    DetailRow("شناسه دریافت‌کننده", order.recipientId)
                    DetailRow("قیمت پرداخت‌شده", formatCurrencyAmount(order.priceMinor, order.currency))
                    DetailRow("تاریخ ثبت", formatPersianDateTime(order.createdAtEpochMs))
                    DetailRow("آخرین تغییر وضعیت", formatPersianDateTime(order.updatedAtEpochMs))
                    if (order.notes.isNotBlank()) {
                        DetailRow("توضیحات", order.notes)
                    }
                    if (!order.rejectionReason.isNullOrBlank()) {
                        HorizontalDivider(color = ArianaColors.Divider)
                        Text("دلیل رد یا لغو:", style = ArianaTypography.Caption.copy(color = ArianaColors.Error, fontWeight = FontWeight.Bold))
                        Text(order.rejectionReason, style = ArianaTypography.Body.copy(color = ArianaColors.Error))
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("تاریخچه وضعیت سفارش", style = ArianaTypography.SectionHeading)
                    CustomerPageControls(historyPage)
                    if (historyPage.rows.isEmpty() && !historyPage.loading && historyPage.error == null) {
                        Text("ثبت‌شده در تاریخ ${formatPersianDateTime(order.createdAtEpochMs)}", style = ArianaTypography.Secondary)
                    } else {
                        historyPage.rows.forEach { item ->
                            Row(verticalAlignment = Alignment.Top) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 5.dp)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(ArianaColors.PrimaryBlue)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.toStatus.persianLabel, style = ArianaTypography.CardTitle)
                                    if (item.note.isNotBlank()) Text(item.note, style = ArianaTypography.Secondary)
                                    Text(
                                        text = formatPersianDateTime(item.createdAtEpochMs),
                                        style = ArianaTypography.Caption.copy(color = ArianaColors.TextMuted)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(.42f), style = ArianaTypography.Secondary)
        Spacer(Modifier.width(8.dp))
        Text(value, Modifier.weight(.58f), textAlign = androidx.compose.ui.text.style.TextAlign.End, style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun WalletScreen(
    state: ArianaAppUiState,
    onOpenAddBalance: () -> Unit,
    onOpenFullHistory: () -> Unit
) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user ?: return
    val currency = state.wallet?.currency ?: user.currency
    val balanceMinor = state.wallet?.balanceMinor ?: 0L

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = ArianaSpacing.ScreenHorizontal,
            end = ArianaSpacing.ScreenHorizontal,
            top = 10.dp,
            bottom = 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("کیف پول", style = ArianaTypography.ScreenTitle.copy(fontSize = 16.sp))
        }

        if (!state.isOnline) {
            item { OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs) }
        }

        item {
            ReferenceWalletHero(balanceMinor, currency)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(
                    text = "درخواست شارژ حساب",
                    enabled = state.isOnline,
                    onClick = onOpenAddBalance,
                    modifier = Modifier.weight(1f),
                    testTag = "wallet_add_balance_button"
                )
            }
        }

        if (state.userDeposits.isNotEmpty()) {
            item {
                Text("درخواست‌های شارژ اخیر", style = ArianaTypography.SectionHeading)
            }
            items(state.userDeposits.take(3), key = { "dep_${it.id}" }) { req ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ArianaColors.Surface,
                    border = BorderStroke(1.dp, ArianaColors.Border)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(formatCurrencyAmount(req.amountMinor, req.currency), style = ArianaTypography.CardTitle)
                            Text("مرجع: ${req.paymentReference}", style = ArianaTypography.Secondary)
                            Text(formatPersianDateTime(req.createdAtEpochMs), style = ArianaTypography.Caption)
                        }
                        val statusColor = when (req.status) {
                            DepositStatus.APPROVED -> ArianaColors.Success
                            DepositStatus.PENDING -> ArianaColors.Pending
                            DepositStatus.REJECTED -> ArianaColors.Error
                        }
                        Text(
                            text = req.status.persianLabel,
                            style = ArianaTypography.BodyMedium.copy(color = statusColor, fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("تاریخچه معاملات", style = ArianaTypography.SectionHeading)
                TextButton(onClick = onOpenFullHistory) {
                    Text("مشاهده کامل", color = ArianaColors.PrimaryBlue)
                }
            }
        }

        if (state.userLedger.isEmpty()) {
            item {
                EmptyState(
                    title = "معامله‌ای ثبت نشده است",
                    subtitle = "سوابق شارژ حساب و خریدهای شما اینجا نمایش داده می‌شوند.",
                    icon = Icons.Outlined.ReceiptLong
                )
            }
        } else {
            items(state.userLedger.take(10), key = { it.id }) { tx ->
                TransactionRow(tx = tx)
            }
        }
    }
}

internal fun validCustomerPaymentReference(raw: String): Boolean {
    val normalized = raw.filterNot { it.isWhitespace() || it == '-' || it == '\u200c' || it == '\u200d' }
    return raw.trim().length <= 120 && normalized.length >= 3 && !normalized.equals("admin", true)
}

@Composable
fun AddBalanceRequestScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onSubmitRequest: (amountMinor: Long, reference: String, notes: String, receiptUri: String?, requestId: String,
                      paymentMethodId: String, methodRevision: Int) -> Unit
) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user ?: return
    val currency = state.wallet?.currency ?: user.currency
    val paymentMethods = remember { PaymentMethodsRemote() }
    val canLoadMethods = state.isOnline && state.backendMode == BackendMode.LiveSupabase
    var methodsRefresh by remember { mutableIntStateOf(0) }
    val methods = rememberPaymentMethods(user.id, currency.code, canLoadMethods, methodsRefresh, paymentMethods)
    var selectionKey by rememberSaveable(user.id, currency.code) { mutableStateOf<String?>(null) }
    val selected = selectedPaymentMethod(methods.rows, selectionKey, currency.code)
    var amountText by rememberSaveable(user.id, currency.code) { mutableStateOf("") }
    var paymentRef by rememberSaveable(user.id, currency.code) { mutableStateOf("") }
    var notes by rememberSaveable(user.id, currency.code) { mutableStateOf("") }
    var receiptUri by rememberSaveable(user.id, currency.code) { mutableStateOf<String?>(null) }
    val requestId = rememberSaveable(user.id, currency.code) { java.util.UUID.randomUUID().toString() }
    var localError by remember { mutableStateOf<String?>(null) }

    var switchTo by remember(user.id, currency.code, methodsRefresh, canLoadMethods) { mutableStateOf<String?>(null) }
    switchTo?.let { next ->
        AlertDialog(onDismissRequest = { switchTo = null }, title = { Text("تغییر روش پرداخت") },
            text = { Text("مبلغ، شماره پیگیری، توضیحات و رسید قبلی پاک می‌شوند. برای روش جدید، مشخصات پرداخت را دوباره وارد کنید.") },
            confirmButton = {
                TextButton(enabled = !state.actionInProgress, onClick = {
                    amountText = ""; paymentRef = ""; notes = ""; receiptUri = null
                    selectionKey = next
                    switchTo = null
                    localError = null
                }) { Text("تغییر روش") }
            },
            dismissButton = { TextButton(onClick = { switchTo = null }) { Text("انصراف") } })
    }
    var reviewing by remember(user.id, currency.code, selectionKey, methodsRefresh, canLoadMethods) { mutableStateOf(false) }
    Page("افزایش موجودی", onBack) form@{
            if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
            Paper {
                Entry(amountText, { amountText = it.replace('٫','.'); localError = null }, "مبلغ",
                    if (currency == Currency.USD) KeyboardType.Decimal else KeyboardType.Number, "amount_input")
                Entry(paymentRef, { paymentRef = it.take(120); localError = null }, "شمارهٔ پیگیری", tag = "deposit_reference")
                if (state.settings.receiptUploadEnabled) DepositAttachment(receiptUri, { receiptUri = it })
            }
            var paymentOpen by rememberSaveable(user.id) { mutableStateOf(false) }
            if (!paymentOpen && selectionKey == null && receiptUri == null && localError == null && state.actionError == null) {
                TextButton(onClick = { paymentOpen = true }) { CustomerLabel("انتخاب روش پرداخت", color = LinkBlue) }
                return@form
            }
            Spacer(Modifier.height(9.dp))
            Text("ارز حساب  ·  " + currency.persianName, style = ArianaTypography.BodyMedium)
            CustomerGroup {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CustomerPaymentMethodPicker(
                        userId = user.id, state = methods, selected = selected, online = canLoadMethods,
                        onChoose = { key ->
                            if (!state.actionInProgress && key != selectionKey) {
                                if (selectionKey != null && (amountText.isNotBlank() || paymentRef.isNotBlank() || notes.isNotBlank() || receiptUri != null))
                                    switchTo = key
                                else { selectionKey = key; localError = null }
                            }
                        },
                        onRefresh = { methodsRefresh++ },
                        remote = paymentMethods
                    )
                    Text(
                        text = "موجودی پس از تأیید پرداخت توسط مدیر افزایش می‌یابد.",
                        style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryDarkBlue, fontWeight = FontWeight.Bold)
                    )
                }
            }

            if (selected == null) {
                if (selectionKey != null && !methods.loading && !methods.failed && canLoadMethods) {
                    Text("روش قبلی تغییر کرده است. مشخصات روش پرداخت را دوباره بررسی کنید.", style = ArianaTypography.Secondary)
                }
                return@form
            }
            AppTextField(notes, { notes = it.take(1000) }, "توضیحات پرداخت (اختیاری)", singleLine = false)
            val err = localError ?: state.actionError
            if (!err.isNullOrBlank()) {
                ErrorState(message = err)
            }

            PrimaryButton(
                text = "بررسی درخواست شارژ",
                isLoading = state.actionInProgress,
                enabled = canLoadMethods && !state.actionInProgress,
                onClick = {
                    val parsed = parseCurrencyInputToMinor(amountText, currency)
                    if (parsed == null || parsed <= 0L) {
                        localError = if(currency == Currency.USD) "مبلغ مثبت با حداکثر دو رقم اعشار وارد کنید." else "برای این ارز مبلغ صحیح و بدون اعشار وارد کنید."
                    } else if (!validCustomerPaymentReference(paymentRef)) {
                        localError = "شماره پیگیری باید دست‌کم سه حرف یا رقم داشته باشد."
                    } else {
                        localError = null
                        reviewing = true
                    }
                },
                testTag = "submit_deposit_request_button"
            )
            if (reviewing) {
                val parsed = parseCurrencyInputToMinor(amountText, currency)
                ReferenceDialog("بررسی درخواست شارژ", { reviewing = false }, actions = {
                    TextButton(onClick = { reviewing = false }) { Text("ویرایش") }
                    Button(onClick = {
                        if (reviewing && parsed != null && !state.actionInProgress && canLoadMethods) {
                            reviewing = false
                            onSubmitRequest(parsed, paymentRef, notes, receiptUri.takeIf { state.settings.receiptUploadEnabled },
                                requestId, selected.id, selected.revision)
                        }
                    }, enabled = parsed != null && !state.actionInProgress && canLoadMethods,
                        modifier = Modifier.testTag("confirm_deposit_request_button")) { Text("ثبت درخواست") }
                }) {
                    MoneyField("مبلغ", parsed?.let { formatCurrencyAmount(it, currency) }.orEmpty())
                    MoneyField("روش پرداخت", selected.name)
                    MoneyField("حساب مقصد", selected.accountNumber)
                    MoneyField("شماره پیگیری", paymentRef)
                    if (notes.isNotBlank()) MoneyField("توضیحات", notes)
                    if (state.settings.receiptUploadEnabled) Text(if (receiptUri == null) "بدون پیوست" else "رسید پیوست شده است")
                    Text("پس از ثبت، وضعیت درخواست را در کیف پول ببینید.", style = ArianaTypography.Secondary)
                }
            }
    }
}

@Composable private fun DepositAttachment(uri: String?, change: (String?) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var choose by remember { mutableStateOf(false) }
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf(false) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { result ->
        if (result != null) change(result.toString())
    }
    fun fileUri(file: java.io.File) = androidx.core.content.FileProvider.getUriForFile(
        context, context.packageName + ".identity-files", file)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        cameraFile?.let { path ->
            val file = java.io.File(path)
            if (success && file.length() > 0) change(fileUri(file).toString()) else file.delete()
        }
        cameraFile = null
    }
    BlueAction(if (uri == null) "افزودن رسید" else "تعویض رسید") { choose = true }
    if (uri != null) TextButton(onClick = { change(null) }) { CustomerLabel("حذف تصویر رسید") }
    if (cameraError) CustomerLabel("دوربین در دسترس نیست.")
    if (choose) AlertDialog(onDismissRequest = { choose = false },title = { CustomerLabel("افزودن رسید",bold = true) },
        confirmButton = { TextButton(onClick = {
            choose = false
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { CustomerLabel("گالری") } }, dismissButton = { TextButton(onClick = {
            choose = false
            cameraError = false
            runCatching {
                val dir = java.io.File(context.cacheDir, "identity-capture").apply { mkdirs() }
                val file = java.io.File.createTempFile("deposit-", ".jpg", dir)
                cameraFile = file.path
                camera.launch(fileUri(file))
            }.onFailure { cameraFile?.let { java.io.File(it).delete() }; cameraFile = null; cameraError = true }
        }) { CustomerLabel("دوربین") } })
}

@Composable
fun TransactionHistoryScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit
) {
    val types = listOf("همه", "شارژها", "خریدها", "برگشت وجه")
    var selectedType by remember { mutableIntStateOf(0) }

    val filtered = remember(state.userLedger, selectedType) {
        state.userLedger.filter { tx ->
            when (selectedType) {
                1 -> tx.type == LedgerType.MANUAL_DEPOSIT
                2 -> tx.type == LedgerType.ORDER_DEBIT
                3 -> tx.type == LedgerType.ORDER_REFUND
                else -> true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AppHeader(title = "تراکنش‌ها", showBack = true, onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            val user = (state.authState as? AuthUiState.Authenticated)?.user
            ReferenceWalletHero(state.wallet?.balanceMinor ?: 0L, state.wallet?.currency ?: user?.currency ?: Currency.AFN)
            Spacer(Modifier.height(8.dp))
            SegmentedControl(options = types, selectedIndex = selectedType, onSelect = { selectedType = it })
            Spacer(Modifier.height(12.dp))
        }

        if (filtered.isEmpty()) {
            Box(Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(title = "تراکنشی یافت نشد", subtitle = "در این فیلتر هیچ تراکنشی ثبت نشده است.")
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { tx ->
                    TransactionRow(tx = tx)
                }
            }
        }
    }
}
