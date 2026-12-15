package com.example.ui.screens

import kotlinx.coroutines.launch
import kotlinx.serialization.json.put
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.repository.BackendMode
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography

@Composable
fun AdminDashboardScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onOpenOrders: (String) -> Unit,
    onOpenUsers: () -> Unit,
    onOpenDeposits: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenBroadcastAndSettings: () -> Unit,
    onOpenPaymentMethods: () -> Unit,
    onOpenHawala: () -> Unit = {},
    onLogout:(()->Unit)?=null
) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    if (user?.role != UserRole.ADMIN) {
        Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
            AppHeader(title = "پنل مدیریت", showBack = true, onBack = onBack)
            Box(Modifier.padding(16.dp)) { ErrorState("شما اجازه دسترسی به پنل مدیریت را ندارید.") }
        }
        return
    }

    val liveAdminId = user.id.takeIf {
        user.isActive && state.isOnline && state.backendMode == BackendMode.LiveSupabase
    }
    val counts = rememberAdminDashboardCounts(liveAdminId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Row(Modifier.fillMaxWidth().background(ArianaColors.SurfaceMuted).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            com.example.ui.components.ArianaLogoMark(size = 52.dp)
            Column { Text("داشبورد مدیریت", style = ArianaTypography.ScreenTitle); Text(user.fullName,style = ArianaTypography.Secondary) }
        }




        if (!state.isOnline) {
            OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        }

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            DashboardSalesByCurrency(liveAdminId)
            Text("نیازمند بررسی", style = ArianaTypography.SectionHeading)
            // 6 Practical KPI Cards
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminStatCard(
                    title = "سفارشات در انتظار",
                    value = counts?.openOrders?.toString() ?: "—",
                    icon = Icons.Outlined.PendingActions,
                    accentColor = ArianaColors.Pending,
                    onClick = { onOpenOrders("PROCESSING") },
                    modifier = Modifier.weight(1f)
                )
                AdminStatCard(
                    title = "سفارشات تکمیل‌شده",
                    value = counts?.completedOrders?.toString() ?: "—",
                    icon = Icons.Outlined.TaskAlt,
                    accentColor = ArianaColors.Success,
                    onClick = { onOpenOrders("COMPLETED") },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AdminStatCard(
                    title = "درخواست‌های شارژ",
                    value = counts?.pendingDeposits?.toString() ?: "—",
                    icon = Icons.Outlined.RequestQuote,
                    accentColor = ArianaColors.PrimaryBlue,
                    onClick = onOpenDeposits,
                    modifier = Modifier.weight(1f)
                )
                AdminStatCard(
                    title = "تعداد مشتریان",
                    value = counts?.customers?.toString() ?: "—",
                    icon = Icons.Outlined.Group,
                    accentColor = ArianaColors.CategoryGamesIcon,
                    onClick = onOpenUsers,
                    modifier = Modifier.weight(1f)
                )
            }

            PrimaryButton("مدیریت خدمات و بسته‌ها", onOpenCatalog)
            if (liveAdminId != null) RegistrationReview()
            // Admin Navigation Modules
            Text("بخش‌های مدیریتی", style = ArianaTypography.SectionHeading)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column {
                    AdminMenuItem(counts?.let { "مدیریت تمام سفارشات (${it.totalOrders})" } ?: "مدیریت تمام سفارشات", Icons.Outlined.ShoppingBag) { onOpenOrders("ALL") }
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem(counts?.let { "درخواست‌های شارژ حساب (${it.pendingDeposits} جدید)" } ?: "درخواست‌های شارژ حساب", Icons.Outlined.AccountBalanceWallet, onOpenDeposits)
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem("مشتریان و شارژ دستی حساب", Icons.Outlined.People, onOpenUsers)
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem("بازی‌ها، بسته‌ها، قیمت‌ها، اپراتورها و بنرها", Icons.Outlined.Inventory2, onOpenCatalog)
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem("گزارش فروش، دفتر مالی و تاریخچه فعالیت‌ها", Icons.Outlined.Assessment, onOpenReports)
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem("ارسال اعلان و تنظیمات عمومی سیستم", Icons.Outlined.Settings, onOpenBroadcastAndSettings)
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem("روش‌های پرداخت شارژ", Icons.Outlined.Payments, onOpenPaymentMethods)
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminMenuItem("حواله‌ها", Icons.Outlined.Send, onOpenHawala)
                }
            }
            TreasuryPanel()
            // The device credential provider manages the manager's passkey.
            if(onLogout!=null) TextButton(onClick=onLogout){Text("خروج از حساب مدیر")}
        }
    }
}

@Composable
private fun AdminMenuItem(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = title, tint = ArianaColors.PrimaryBlue, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(title, style = ArianaTypography.BodyMedium)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = ArianaColors.TextMuted)
    }
}

@Composable
fun AdminOrdersScreen(
    state: ArianaAppUiState,
    initialFilter: String,
    onBack: () -> Unit,
    onOpenOrderDetail: (String) -> Unit
) {
    val filters = listOf("همه", "در انتظار / پردازش", "تکمیل شده", "لغو شده")
    var selectedTab by remember(initialFilter) {
        mutableIntStateOf(
            when (initialFilter) {
                "PROCESSING", "PENDING" -> 1
                "COMPLETED" -> 2
                "CANCELLED" -> 3
                else -> 0
            }
        )
    }
    var search by remember { mutableStateOf("") }

    val cachedFiltered = remember(state.allOrders, selectedTab, search) {
        state.allOrders.filter { o ->
            val tabMatch = when (selectedTab) {
                1 -> o.status == OrderStatus.PENDING || o.status == OrderStatus.PROCESSING
                2 -> o.status == OrderStatus.COMPLETED
                3 -> o.status == OrderStatus.CANCELLED
                else -> true
            }
            val qMatch = search.isBlank() ||
                o.orderNumber.contains(search, true) ||
                o.recipientId.contains(search, true) ||
                o.packageLabel.contains(search, true)
            tabMatch && qMatch
        }
    }

    val params=mapOf("q" to search,"status" to when(selectedTab){1->"open";2->"completed";3->"cancelled";else->""})
    val page=rememberBusinessWindow(state,Pair("adminOrders",params),cachedFiltered) { source,cursor->source.orders(params,cursor) }
    val filtered=page.rows
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AppHeader(title = "مدیریت سفارشات", showBack = true, onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            SearchBar(query = search, onQueryChange = { search = it }, placeholder = "جستجوی سفارش یا شناسه گیرنده...")
            Spacer(Modifier.height(10.dp))
            SegmentedControl(options = filters, selectedIndex = selectedTab, onSelect = { selectedTab = it })
            Spacer(Modifier.height(12.dp))
        }

        BusinessPageControls(page)
        if (filtered.isEmpty() && !page.loading) {
            Box(Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(title = "سفارشی وجود ندارد", subtitle = "در این فیلتر سفارشی ثبت نشده است.")
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id },contentType = { "order" }) { order ->
                    OrderCard(order = order, onClick = { onOpenOrderDetail(order.id) })
                }
            }
        }
    }
}

@Composable
fun AdminOrderDetailScreen(
    state: ArianaAppUiState,
    order: Order?,
    onBack: () -> Unit,
    onUpdateStatus: (OrderStatus, String) -> Unit
) {
    var note by remember { mutableStateOf("") }
    var confirmCancel by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    var execution by remember(order?.id) { mutableStateOf<org.json.JSONObject?>(null) }
    var executionError by remember(order?.id) { mutableStateOf("") }
    var executionBusy by remember(order?.id) { mutableStateOf(false) }
    val connected=state.backendMode==com.example.data.repository.BackendMode.LiveSupabase
    suspend fun handleJob(action:String) {
        val id=order?.id ?: return
        executionBusy=true
        try {
            val result=com.example.data.remote.JahanApi.rpc("jahan_order_execution",kotlinx.serialization.json.buildJsonObject{
                put("p_order_id",id);put("p_action",action);put("p_note",note.trim())
            })
            execution=org.json.JSONObject(result.data);executionError=""
        } catch(e:Exception){execution=null;executionError="وضعیت اجرا تأیید نشد؛ تازه‌سازی کنید."}
        finally{executionBusy=false}
    }
    LaunchedEffect(order?.id,state.isOnline){if(connected && state.isOnline)handleJob("read")}
    val customerPage=rememberBusinessWindow(state,Pair("orderCustomer",order?.userId),
        state.allUsers.filter { it.id==order?.userId }.map { com.example.data.repository.CustomerRow(it,null) }) { source,cursor->
        source.users(mapOf("id" to checkNotNull(order).userId),cursor)
    }
    val mine=execution?.optBoolean("mine")==true
    val uncertain=execution?.optBoolean("uncertain")==true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        AppHeader(title = "انجام و مدیریت سفارش", showBack = true, onBack = onBack)

        if (order == null) {
            Box(Modifier.padding(16.dp)) { LoadingState() }
            return
        }

        val customer = customerPage.rows.firstOrNull()?.user
        val isFinal = order.status == OrderStatus.COMPLETED || order.status == OrderStatus.CANCELLED

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ArianaColors.SuccessSoft) {
                    Text(state.actionMessage, style = ArianaTypography.BodyMedium.copy(color = ArianaColors.Success), modifier = Modifier.padding(12.dp))
                }
            }
            if (!state.actionError.isNullOrBlank()) {
                ErrorState(state.actionError)
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(order.packageLabel, style = ArianaTypography.SectionHeading)
                        StatusIndicator(order.status)
                    }
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminRow("شماره سفارش", order.orderNumber)
                    AdminRow("مشتری", customer?.fullName ?: order.userId)
                    AdminRow("شناسه دریافت‌کننده", order.recipientId)
                    AdminRow("مبلغ", formatCurrencyAmount(order.priceMinor, order.currency))
                    AdminRow("تاریخ ثبت", formatPersianDateTime(order.createdAtEpochMs))
                    if (order.notes.isNotBlank()) AdminRow("توضیحات مشتری", order.notes)
                }
            }

            if (!isFinal) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ArianaColors.Surface,
                    border = BorderStroke(1.dp, ArianaColors.Border)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("عملیات اجرایی مدیر", style = ArianaTypography.SectionHeading)
                        if(connected){
                            Text(when{execution==null->"وضعیت مسئول در حال بررسی";mine&&uncertain->"مسئول: شما؛ نتیجهٔ اپراتور نامعلوم";mine->"مسئول اجرا: شما";execution?.isNull("manager")==false->"مسئول دیگر: "+execution?.optString("manager");else->"بدون مسئول"})
                            TextButton(enabled=!executionBusy,onClick={scope.launch{handleJob("read")}}){Text("تازه‌سازی وضعیت")}
                            if(!mine && execution?.isNull("manager")==true) TextButton(enabled=!executionBusy,onClick={scope.launch{handleJob("claim")}}){Text("گرفتن مسئولیت اجرا")}
                            if(mine) TextButton(enabled=!executionBusy && note.isNotBlank(),onClick={scope.launch{handleJob(if(uncertain)"resolved" else "uncertain")}}){Text(if(uncertain)"ثبت رفع ابهام با توضیح" else "ثبت نتیجهٔ نامعلوم اپراتور")}
                            if(executionError.isNotEmpty()) Text(executionError)
                        }
                        AppTextField(
                            value = note,
                            onValueChange = { note = it.take(500) },
                            label = "مرجع انجام خدمت یا دلیل لغو",
                            testTag="execution_reference",
                            placeholder = "مثال: UC ارسال شد یا شماره اشتباه است"
                        )
                        PrimaryButton(
                            text = "تکمیل سفارش (انجام شد)",
                            enabled = state.isOnline && (!connected || mine && !uncertain && note.isNotBlank()) && !executionBusy,
                            isLoading = state.actionInProgress,
                            onClick = { onUpdateStatus(OrderStatus.COMPLETED, note.ifBlank { "تحویل کامل خدمت توسط مدیر" }) },
                            testTag = "admin_complete_order_button"
                        )
                        SecondaryButton(
                            text = "لغو سفارش و برگشت وجه",
                            enabled = state.isOnline && (!connected || mine && !uncertain && note.isNotBlank()) && !executionBusy,
                            tint = ArianaColors.Error,
                            onClick = { confirmCancel = true }
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ArianaColors.SurfaceMuted
                ) {
                    Text(
                        text = "این سفارش به وضعیت نهایی (${order.status.persianLabel}) رسیده و برای جلوگیری از تغییر تکراری یا برگشت وجه مضاعف قفل شده است.",
                        style = ArianaTypography.Secondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            val admin = (state.authState as? AuthUiState.Authenticated)?.user
            if (order.status == OrderStatus.COMPLETED && state.isOnline &&
                state.backendMode == BackendMode.LiveSupabase && admin?.role == UserRole.ADMIN && admin.isActive
            ) {
                AdminFulfillmentCostCard(adminId = admin.id, order = order)
            }
        }
    }

    if (confirmCancel && order != null) {
        ConfirmationDialog(
            title = "لغو سفارش و برگشت وجه",
            message = "آیا مطمئن هستید؟ مبلغ ${formatCurrencyAmount(order.priceMinor, order.currency)} فقط یک‌بار به کیف پول مشتری برگردانده می‌شود.",
            confirmText = "تأیید لغو و برگشت",
            isDestructive = true,
            onConfirm = {
                confirmCancel = false
                onUpdateStatus(OrderStatus.CANCELLED, note.ifBlank { "لغو توسط مدیر" })
            },
            onDismiss = { confirmCancel = false }
        )
    }
}

@Composable
internal fun AdminRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = ArianaTypography.Secondary)
        Text(value, style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun AdminDepositsScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onLoadReceipt: suspend (DepositRequest) -> Result<ByteArray>,
    onReviewDeposit: (depositId: String, approve: Boolean, note: String) -> Unit
) {
    var noteById by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedReceipt by remember { mutableStateOf<DepositRequest?>(null) }
    var selectedPaymentSnapshot by remember { mutableStateOf<String?>(null) }
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    if (user?.role == UserRole.ADMIN && state.isOnline) {
        selectedPaymentSnapshot?.let { requestId ->
            DepositMethodDetailsDialog(user.id, requestId) { selectedPaymentSnapshot = null }
        }
    }
    selectedReceipt?.let { request ->
        PrivateReceiptDialog(
            request = request,
            onLoadReceipt = onLoadReceipt,
            onDismiss = { selectedReceipt = null }
        )
    }

    val page=rememberBusinessWindow(state,"adminDeposits",state.allDeposits) { source,cursor->source.deposits(emptyMap(),cursor) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AppHeader(title = "درخواست‌های شارژ حساب", showBack = true, onBack = onBack)

        if (!state.actionMessage.isNullOrBlank()) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = ArianaColors.SuccessSoft, modifier = Modifier.fillMaxWidth()) {
                    Text(state.actionMessage, color = ArianaColors.Success, modifier = Modifier.padding(12.dp))
                }
            }
        }
        if (!state.actionError.isNullOrBlank()) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { ErrorState(state.actionError) }
        }

        BusinessPageControls(page)
        if (page.rows.isEmpty() && !page.loading) {
            Box(Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(title = "درخواست شارژی وجود ندارد", subtitle = "درخواست‌های ثبت‌شده توسط مشتریان اینجا نمایش داده می‌شوند.")
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(page.rows, key = { it.id }, contentType = { "deposit" }) { dep ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArianaColors.Surface,
                        border = BorderStroke(1.dp, ArianaColors.Border)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(dep.userName, style = ArianaTypography.SectionHeading)
                                Text(
                                    text = formatCurrencyAmount(dep.amountMinor, dep.currency),
                                    style = ArianaTypography.SectionHeading.copy(color = ArianaColors.PrimaryBlue)
                                )
                            }
                            Text("شماره پیگیری: ${dep.paymentReference}", style = ArianaTypography.BodyMedium)
                            if (dep.notes.isNotBlank()) Text("توضیحات: ${dep.notes}", style = ArianaTypography.Secondary)
                            if (state.backendMode == BackendMode.LiveSupabase && user?.role == UserRole.ADMIN) {
                                TextButton(onClick = { selectedPaymentSnapshot = dep.id }, enabled = state.isOnline) {
                                    Text("روش پرداخت زمان ثبت")
                                }
                            }
                            if (state.backendMode == BackendMode.LiveSupabase && !dep.receiptUri.isNullOrBlank()) {
                                TextButton(onClick = { selectedReceipt = dep }, enabled = state.isOnline) {
                                    Text("مشاهدهٔ رسید خصوصی")
                                }
                            }
                            Text("وضعیت: ${dep.status.persianLabel} • ${formatPersianDateTime(dep.createdAtEpochMs)}", style = ArianaTypography.Caption)

                            if (dep.status == DepositStatus.PENDING) {
                                AppTextField(
                                    value = noteById[dep.id] ?: "",
                                    onValueChange = { txt -> noteById = noteById + (dep.id to txt) },
                                    label = "یادداشت مدیر",
                                    placeholder = "تایید دریافت وجه..."
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PrimaryButton(
                                        text = "تأیید و شارژ حساب",
                                        enabled = state.isOnline && !state.actionInProgress,
                                        onClick = { onReviewDeposit(dep.id, true, noteById[dep.id] ?: "") },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SecondaryButton(
                                        text = "رد درخواست",
                                        enabled = state.isOnline && !state.actionInProgress && !noteById[dep.id].isNullOrBlank(),
                                        tint = ArianaColors.Error,
                                        onClick = { noteById[dep.id]?.trim()?.takeIf(String::isNotEmpty)?.let { onReviewDeposit(dep.id, false, it) } },
                                        modifier = Modifier.weight(1f)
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
private fun PrivateReceiptDialog(
    request: DepositRequest,
    onLoadReceipt: suspend (DepositRequest) -> Result<ByteArray>,
    onDismiss: () -> Unit
) {
    var image by remember(request.id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(request.id) { mutableStateOf(false) }
    LaunchedEffect(request.id) {
        try {
            val bytes = onLoadReceipt(request).getOrThrow()
            image = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                require(options.outWidth in 1..16000 && options.outHeight in 1..16000)
                options.inJustDecodeBounds = false
                var sample = 1
                while (maxOf(options.outWidth, options.outHeight) / sample > 1600) sample *= 2
                options.inSampleSize = sample
                requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)).asImageBitmap()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رسید پرداخت") },
        text = {
            val loaded = image
            when {
                failed -> ErrorState("رسید قابل مشاهده نیست. اتصال و ورود دومرحله‌ای مدیر را بررسی کنید.")
                loaded != null -> Image(
                    bitmap = loaded, contentDescription = "رسید خصوصی مشتری",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit
                )
                else -> CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}
