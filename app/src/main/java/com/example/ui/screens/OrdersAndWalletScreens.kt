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

/**
 * Reference Image 2 Right — Orders Screen
 */
@Composable
fun OrdersScreen(
    state: ArianaAppUiState,
    onOpenOrderDetails: (String) -> Unit
) {
    val filterLabels = listOf("همه", "در حال پردازش", "تکمیل شده", "لغو شده")
    var selectedFilter by remember { mutableIntStateOf(0) }
    var searchFilter by remember { mutableStateOf("") }
    var showSearchField by remember { mutableStateOf(false) }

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
                order.recipientId.contains(searchFilter, true)
            statusMatches && queryMatches
        }
    }

    val owner=(state.authState as? AuthUiState.Authenticated)?.user?.id.orEmpty()
    val params=mapOf("user_id" to owner,"q" to searchFilter,"status" to when(selectedFilter){1->"open";2->"completed";3->"cancelled";else->""})
    val page=rememberBusinessWindow(state,Pair("orders",params),cachedOrders) { source,cursor->source.orders(params,cursor) }
    val filteredOrders=page.rows
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
    ) {
        // Header matching Reference Image 2 Right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ArianaSpacing.HeaderHeight)
                .padding(horizontal = ArianaSpacing.ScreenHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "سفارش‌ها",
                style = ArianaTypography.ScreenTitle.copy(fontSize = 16.sp)
            )
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .shadow(4.dp, RoundedCornerShape(14.dp), ambientColor = ArianaColors.ShadowColor.copy(alpha = 0.06f))
                    .clip(RoundedCornerShape(14.dp))
                    .background(ArianaColors.Surface)
                    .border(1.dp, ArianaColors.Border, RoundedCornerShape(14.dp))
                    .clickable { showSearchField = !showSearchField }
                    .testTag("orders_filter_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = "فیلتر سفارش‌ها",
                    tint = ArianaColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (!state.isOnline) {
            OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        }

        Column(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            if (showSearchField) {
                SearchBar(
                    query = searchFilter,
                    onQueryChange = { searchFilter = it },
                    placeholder = "جستجو بر اساس شماره سفارش یا محصول..."
                )
                Spacer(Modifier.height(10.dp))
            }
            SegmentedControl(
                options = filterLabels,
                selectedIndex = selectedFilter,
                onSelect = { selectedFilter = it }
            )
            Spacer(Modifier.height(14.dp))
        }

        BusinessPageControls(page)
        if (filteredOrders.isEmpty() && !page.loading) {
            Box(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
                EmptyState(
                    title = "سفارشی یافت نشد",
                    subtitle = "در این بخش هنوز سفارشی ثبت نشده است.",
                    icon = Icons.Outlined.ShoppingBag
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = ArianaSpacing.ScreenHorizontal,
                    end = ArianaSpacing.ScreenHorizontal,
                    bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filteredOrders, key = { it.id },contentType = { "order" }) { order ->
                    OrderCard(
                        order = order,
                        onClick = { onOpenOrderDetails(order.id) }
                    )
                }
            }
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
    val historyPage=rememberBusinessWindow(state,Pair("order-history",order?.id),history){source,cursor->
        source.history(mapOf("order_id" to checkNotNull(order).id),cursor)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        AppHeader(title = "جزئیات سفارش", showBack = true, onBack = onBack)

        if (order == null) {
            Box(Modifier.padding(16.dp)) { LoadingState() }
            return
        }

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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
                        Text(order.packageLabel, style = ArianaTypography.SectionHeading)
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
                    DetailRow("شماره سفارش", order.orderNumber)
                    DetailRow("نوع خدمت", order.serviceType.persianLabel)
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
                    BusinessPageControls(historyPage)
                    if (historyPage.rows.isEmpty() && !historyPage.loading) {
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
                                    Text(item.note, style = ArianaTypography.Secondary)
                                    Text(
                                        text = "${item.changedBy} • ${formatPersianDateTime(item.createdAtEpochMs)}",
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
        Text(label, style = ArianaTypography.Secondary)
        Text(value, style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold))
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
    var amountText by rememberSaveable { mutableStateOf("") }
    var paymentRef by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var receiptUri by rememberSaveable { mutableStateOf<String?>(null) }
    val requestId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    var localError by remember { mutableStateOf<String?>(null) }

    ReferenceFrame(Modifier.safeDrawingPadding()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        ReferenceTop("شارژ موجودی کیف پول", onBack)

        if (!state.isOnline) {
            OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        }

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BalancePanel(currency.symbolLabel, state.wallet?.let { formatCurrencyAmount(it.balanceMinor,currency) } ?: "—", state.wallet?.balanceMinor == 0L, Modifier.height(118.ru))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ArianaColors.PrimaryBlueSoft,
                border = BorderStroke(1.dp, ArianaColors.PrimaryBlue.copy(alpha = 0.25f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CustomerPaymentMethodPicker(
                        userId = user.id, state = methods, selected = selected, online = canLoadMethods,
                        onChoose = { selectionKey = it; localError = null },
                        onRefresh = { methodsRefresh++ },
                        remote = paymentMethods
                    )
                    Text(
                        text = "توجه: ثبت درخواست به‌تنهایی موجودی را افزایش نمی‌دهد؛ پس از بررسی و تایید مدیر حساب شما شارژ می‌شود.",
                        style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryDarkBlue, fontWeight = FontWeight.Bold)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    AmountInput(
                        value = amountText,
                        onValueChange = { amountText = it; localError = null },
                        currency = currency
                    )
                    AppTextField(
                        value = paymentRef,
                        testTag="deposit_reference",
                        onValueChange = { paymentRef = it.take(120); localError = null },
                        label = "شماره پیگیری / مرجع پرداخت",
                        placeholder = "شماره درج‌شده روی رسید یا مرجع پرداخت",
                        leadingIcon = Icons.Outlined.ConfirmationNumber
                    )
                    AppTextField(
                        value = notes,
                        onValueChange = { notes = it.take(1000) },
                        label = "توضیحات پرداخت",
                        placeholder = "نام بانک، صرافی یا یادداشت...",
                        leadingIcon = Icons.Outlined.Description,
                        singleLine = false
                    )
                    if (state.settings.receiptUploadEnabled) {
                        ReceiptAttachmentPicker(
                            selectedUri = receiptUri,
                            onUriSelected = { receiptUri = it }
                        )
                    }
                }
            }

            val err = localError ?: state.actionError
            if (!err.isNullOrBlank()) {
                ErrorState(message = err)
            }

            PrimaryButton(
                text = "ثبت درخواست شارژ",
                isLoading = state.actionInProgress,
                enabled = canLoadMethods && selected != null && !state.actionInProgress,
                onClick = {
                    val parsed = parseCurrencyInputToMinor(amountText, currency)
                    if (parsed == null || parsed <= 0L) {
                        localError = if(currency == Currency.USD) "مبلغ مثبت با حداکثر دو رقم اعشار وارد کنید." else "برای این ارز مبلغ صحیح و بدون اعشار وارد کنید."
                    } else if (paymentRef.trim().length < 3) {
                        localError = "شماره پیگیری یا مرجع پرداخت را وارد کنید."
                    } else if (selected != null) {
                        onSubmitRequest(parsed, paymentRef, notes,
                            receiptUri.takeIf { state.settings.receiptUploadEnabled }, requestId,
                            selected.id, selected.revision)
                    }
                },
                testTag = "submit_deposit_request_button"
            )
        }
    }
    }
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
