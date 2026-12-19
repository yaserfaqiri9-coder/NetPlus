package com.example.ui.screens

import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.scale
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
    onLogout: (() -> Unit)? = null,
    onRegistrations: () -> Unit = onOpenUsers,
    onCredit: () -> Unit = onOpenUsers,
    onNotifications: () -> Unit = onOpenUsers,
    onActivity: () -> Unit = onOpenReports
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
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding().navigationBarsPadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))) {
                Image(painterResource(com.example.R.drawable.jahan_orbit), androidx.compose.ui.res.stringResource(com.example.R.string.app_name),
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Column(Modifier.weight(1f)) {
                Text(androidx.compose.ui.res.stringResource(com.example.R.string.app_name), style = ArianaTypography.ScreenTitle, color = PanelInk)
                Text("پنل مدیریت", style = ArianaTypography.Caption)
            }
            IconButton(onClick = onNotifications, modifier = Modifier.testTag("admin_notifications")) {
                Surface(color = Color.White, shape = CircleShape, border = BorderStroke(1.dp, ArianaColors.Border)) {
                    Icon(Icons.Outlined.Notifications, "اعلان‌ها", Modifier.padding(10.dp), tint = PanelInk)
                }
            }
        }
        if (!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        Spacer(Modifier.height(14.dp))
        DashboardSalesByCurrency(liveAdminId, onOpenReports)
        Text("نیاز به بررسی", Modifier.padding(top = 18.dp, bottom = 8.dp), style = ArianaTypography.SectionHeading, color = PanelInk)
        AdminWorkQueue(liveAdminId, { onOpenOrders("OPEN") }, onOpenDeposits, onRegistrations)
        Text("دسترسی سریع", Modifier.padding(top = 18.dp, bottom = 8.dp), style = ArianaTypography.SectionHeading, color = PanelInk)
        Row(Modifier.fillMaxWidth()) {
            listOf(Triple("شارژ دستی", Icons.Outlined.AddCard, onCredit),
                Triple("بسته‌ها", Icons.Outlined.Inventory2, onOpenCatalog),
                Triple("حواله‌ها", Icons.Outlined.Send, onOpenHawala),
                Triple("گزارش‌ها", Icons.Outlined.BarChart, onOpenReports)).forEach { (label, icon, go) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = go).padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(Modifier.size(48.dp), shape = RoundedCornerShape(15.dp), color = Color.White,
                        border = BorderStroke(1.dp, ArianaColors.Border)) {
                        Icon(icon, null, Modifier.padding(12.dp), tint = PanelBlue)
                    }
                    Text(label, style = ArianaTypography.BodyMedium, fontSize = 12.sp, color = PanelInk)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        AdminLatestActivity(liveAdminId, onActivity)
    }
}

private fun groupShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) 18.dp else 0.dp
    val bottom = if (last) 18.dp else 0.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
fun AdminOrdersScreen(
    state: ArianaAppUiState,
    initialFilter: String,
    onBack: () -> Unit,
    onOpenOrderDetail: (String) -> Unit
) {
    val filters = listOf("همه", "در انتظار", "در جریان", "تکمیل", "لغو")
    val statuses = listOf("", "pending", "processing", "completed", "cancelled")
    var openOnly by rememberSaveable(initialFilter) { mutableStateOf(initialFilter == "OPEN") }
    var selectedTab by rememberSaveable(initialFilter) {
        mutableIntStateOf(
            when (initialFilter) {
                "PENDING" -> 1
                "PROCESSING" -> 2
                "COMPLETED" -> 3
                "CANCELLED" -> 4
                else -> 0
            }
        )
    }
    var search by rememberSaveable { mutableStateOf("") }

    val status = if (openOnly) "open" else statuses[selectedTab]
    val cachedFiltered = remember(state.allOrders, status, search) {
        state.allOrders.filter { o ->
            val tabMatch = when (status) {
                "open" -> o.status == OrderStatus.PENDING || o.status == OrderStatus.PROCESSING
                "" -> true
                else -> o.status.dbValue == status
            }
            val qMatch = search.isBlank() ||
                o.orderNumber.contains(search, true) ||
                o.recipientId.contains(search, true) ||
                o.packageLabel.contains(search, true) || o.productTitle.contains(search, true)
            tabMatch && qMatch
        }
    }

    val params=mapOf("q" to search,"status" to status)
    val page=rememberBusinessWindow(state,Pair("adminOrders",params),cachedFiltered) { source,cursor->source.orders(params,cursor) }
    val filtered=page.rows
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AdminPanelHeader(if (openOnly) "سفارش‌های منتظر و در جریان" else "سفارش‌ها", onBack)

        Column(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            SearchBar(query = search, onQueryChange = { search = it.take(100) }, placeholder = "جستجوی سفارش یا شناسه گیرنده...")
            Spacer(Modifier.height(10.dp))
            if (openOnly) {
                TextButton(onClick = { openOnly = false; selectedTab = 0 }) { Text("مشاهده همه سفارش‌ها") }
            } else SegmentedControl(options = filters, selectedIndex = selectedTab, onSelect = { selectedTab = it })
            Spacer(Modifier.height(12.dp))
        }

        if (page.loading || page.error != null || page.page > 0 || page.next != null) BusinessPageControls(page)
        if (filtered.isEmpty() && !page.loading && page.error == null) {
            Box(Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(title = "سفارشی وجود ندارد", subtitle = "در این فیلتر سفارشی ثبت نشده است.")
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                items(filtered, key = { it.id },contentType = { "order" }) { order ->
                    val shape = groupShape(order.id == filtered.first().id, order.id == filtered.last().id)
                    Row(Modifier.fillMaxWidth().clip(shape).background(Color.White)
                        .clickable { onOpenOrderDetail(order.id) }.testTag("order_card_${order.id}")
                        .padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(order.packageLabel, style = ArianaTypography.CardTitle, color = PanelInk)
                            Text(order.orderNumber + " · " + formatCurrencyAmount(order.priceMinor, order.currency),
                                style = ArianaTypography.Secondary)
                            order.receiptField("customer")?.let { Text("مشتری: $it", style = ArianaTypography.BodyMedium) }
                            order.receiptField("network")?.let { Text(it,style = ArianaTypography.Caption) }
                            Text(order.recipientId, style = ArianaTypography.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        CopyRecipient(order)
                        StatusIndicator(order.status)
                    }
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
    onUpdateStatus: (OrderStatus, String) -> Unit,
    onCustomer: ((String) -> Unit)? = null
) {
    var note by remember(order?.id) { mutableStateOf("") }
    var confirmCancel by remember(order?.id) { mutableStateOf(false) }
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
        AdminPanelHeader("جزئیات سفارش", onBack)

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
                        Text(order.packageLabel, Modifier.weight(1f), style = ArianaTypography.SectionHeading)
                        StatusIndicator(order.status)
                    }
                    HorizontalDivider(color = ArianaColors.Divider)
                    AdminRow("شماره سفارش", order.orderNumber)
                    order.receiptField("customer")?.let { AdminRow("نام مشتری",it) }
                    order.receiptField("sender")?.let { AdminRow("ثبت‌کننده",it) }
                    order.receiptField("network")?.let { AdminRow("شبکه",it) }
                    if (onCustomer != null) AdminPanelRow("حساب ثبت‌کننده", Icons.Outlined.Person, "مشاهده مشتری") {
                        onCustomer(order.userId)
                    }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { AdminRow("شناسه دریافت‌کننده", order.recipientId) }
                        CopyRecipient(order)
                    }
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
                        if (connected && !mine) {
                            when {
                                executionBusy -> LinearProgressIndicator()
                                execution == null -> {
                                    Text(executionError.ifBlank { "بررسی وضعیت سفارش" })
                                    TextButton(onClick={scope.launch{handleJob("read")}}){Text("بررسی دوباره")}
                                }
                                execution?.isNull("manager") == true ->
                                    Column {
                                        PrimaryButton(text="شروع انجام سفارش", enabled=state.isOnline, onClick={scope.launch{handleJob("claim")}})
                                        Text("برای ویرایش یا برگشت وجه، ابتدا انجام سفارش را شروع کنید.",style=ArianaTypography.Secondary)
                                    }
                                else -> Text("سفارش در دست بررسی مدیر دیگری است.")
                            }
                        } else {
                        if (uncertain) Text("نتیجهٔ تحویل نامعلوم است. دوباره ارسال نکنید.")
                        AppTextField(
                            value = note,
                            onValueChange = { note = it.take(500) },
                            label = "مرجع انجام خدمت یا دلیل لغو",
                            testTag="execution_reference",
                            placeholder = "مثال: UC ارسال شد یا شماره اشتباه است"
                        )
                        if(mine) TextButton(enabled=!executionBusy && state.isOnline && note.isNotBlank(),onClick={scope.launch{handleJob(if(uncertain)"resolved" else "uncertain")}}){
                            Text(if(uncertain)"ثبت نتیجهٔ بررسی" else "نتیجهٔ تحویل نامعلوم است")
                        }
                        if (!uncertain) {
                        PrimaryButton(
                            text = "تکمیل سفارش",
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
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ArianaColors.SurfaceMuted
                ) {
                    Text(
                        text = "وضعیت نهایی: ${order.status.persianLabel}. سابقهٔ مالی این سفارش حفظ می‌شود.",
                        style = ArianaTypography.Secondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            JahanReceipt(order.publicReceipt())
            var extra by remember(order.id) { mutableStateOf(false) }
            val admin = (state.authState as? AuthUiState.Authenticated)?.user
            if (connected && order.status==OrderStatus.COMPLETED)
                TextButton(onClick={extra=!extra}) { Text(if(extra)"بستن گزینه‌ها" else "گزینه‌های مالی") }
            if (connected && state.isOnline && admin?.role==UserRole.ADMIN && admin.isActive &&
                (order.status==OrderStatus.COMPLETED || order.status!=OrderStatus.CANCELLED && mine && !uncertain && !executionBusy))
                OrderCorrections(order,onBack)
            if (extra && order.status == OrderStatus.COMPLETED && state.isOnline &&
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
        Text(value, Modifier.weight(1f).padding(start = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold))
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

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val status = listOf("pending", "approved", "rejected", "")[tab]
    val cached = state.allDeposits.filter { status.isEmpty() || it.status.dbValue == status }
    val page = rememberBusinessWindow(state, "adminDeposits" to status, cached) { source, cursor ->
        source.deposits(mapOf("status" to status), cursor)
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var decision by remember { mutableStateOf<Boolean?>(null) }
    val current = page.rows.firstOrNull { it.id == selected }
    fun closeDetail() { selected = null; decision = null }
    BackHandler(enabled = selected != null && decision == null) { closeDetail() }
    LaunchedEffect(page.loading, current?.id, current?.status, state.actionInProgress) {
        if (!page.loading && !state.actionInProgress && current == null) closeDetail()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AdminPanelHeader(if (selected == null) "درخواست‌های شارژ" else "بررسی شارژ") {
            if (selected == null) onBack() else closeDetail()
        }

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

        if (selected == null) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                SegmentedControl(listOf("در انتظار", "تأیید شده", "رد شده", "همه"), tab, { tab = it })
            }
            if (page.loading || page.error != null || page.page > 0 || page.next != null) BusinessPageControls(page)
            if (page.rows.isEmpty() && !page.loading && page.error == null) {
                Box(Modifier.padding(16.dp)) {
                    EmptyState(title = "درخواستی پیدا نشد", subtitle = "در این بخش درخواست شارژ وجود ندارد.")
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    items(page.rows, key = { it.id }, contentType = { "deposit" }) { dep ->
                        Row(Modifier.fillMaxWidth().clip(groupShape(dep.id == page.rows.first().id, dep.id == page.rows.last().id))
                            .background(Color.White).clickable { selected = dep.id }
                            .testTag("admin_deposit_row").padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Outlined.CreditCard, null, Modifier.size(34.dp)
                                .background(ArianaColors.CategoryRechargeBg, RoundedCornerShape(10.dp)).padding(7.dp),
                                tint = ArianaColors.CategoryRechargeIcon)
                            Column(Modifier.weight(1f)) {
                                Text(dep.userName, style = ArianaTypography.CardTitle, color = PanelInk)
                                Text(if (tab == 3) dep.status.persianLabel else dep.paymentReference, style = ArianaTypography.Caption,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatCurrencyAmount(dep.amountMinor, dep.currency), style = ArianaTypography.BodyMedium, color = PanelInk)
                            Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(17.dp), tint = ArianaColors.TextMuted)
                        }
                    }
                }
            }
        } else if (current == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            val dep = current
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                AdminPanelGroup {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AdminRow("مشتری", dep.userName)
                        AdminRow("مبلغ", formatCurrencyAmount(dep.amountMinor, dep.currency))
                        AdminRow("شماره پیگیری", dep.paymentReference)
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
                                placeholder = "برای رد درخواست دلیل را بنویسید"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrimaryButton(text = "تأیید و شارژ", enabled = state.isOnline && !state.actionInProgress,
                                    onClick = { decision = true }, modifier = Modifier.weight(1f))
                                SecondaryButton(text = "رد درخواست", tint = ArianaColors.Error,
                                    enabled = state.isOnline && !state.actionInProgress && !noteById[dep.id].isNullOrBlank(),
                                    onClick = { decision = false }, modifier = Modifier.weight(1f))
                            }
                        } else if (!dep.adminNote.isNullOrBlank()) {
                            AdminRow("یادداشت مدیر", dep.adminNote)
                        }
                    }
                }
            }
            decision?.let { approve ->
                val note = noteById[dep.id].orEmpty().trim()
                val title = if (approve) "تأیید و شارژ حساب" else "تأیید رد درخواست"
                ConfirmationDialog(title, dep.userName + "\n" + formatCurrencyAmount(dep.amountMinor, dep.currency) +
                    "\nشماره پیگیری: " + dep.paymentReference + if (note.isNotBlank()) "\n" + note else "",
                    confirmText = "تأیید", isDestructive = !approve, onConfirm = {
                        decision = null
                        if (state.isOnline && !state.actionInProgress && dep.status == DepositStatus.PENDING &&
                            (approve || note.isNotBlank())) onReviewDeposit(dep.id, approve, note)
                    }, onDismiss = { decision = null })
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
