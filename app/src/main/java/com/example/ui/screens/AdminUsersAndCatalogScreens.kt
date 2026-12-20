package com.example.ui.screens

import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.remote.AccountAssistanceOperator
import com.example.data.remote.JahanConfig
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography

@Composable
fun AdminUsersScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onOpenUserDetail: (String) -> Unit,
    showRequests: Boolean = false,
    onRegistrations: (() -> Unit)? = null,
    choosingForCredit: Boolean = false
) {
    val manager = (state.authState as? AuthUiState.Authenticated)?.user
        ?.takeIf { it.role == UserRole.ADMIN && it.isActive }
    var showAssistance by remember(manager?.id, showRequests) { mutableStateOf(showRequests) }
    if (showAssistance && manager != null && state.isOnline && JahanConfig.isConfigured) {
        val operator = remember(manager.id) { AccountAssistanceOperator(manager.id) }
        AdminAccountAssistanceDialog(operator = operator, onClose = { showAssistance = false })
    }
    LaunchedEffect(state.isOnline) { if (!state.isOnline) showAssistance = false }

    var query by rememberSaveable { mutableStateOf("") }
    val cachedFiltered = remember(state.allUsers, query) {
        state.allUsers.filter {
            query.isBlank() ||
                it.fullName.contains(query, true) ||
                it.phone.contains(query, true) ||
                it.email.contains(query, true)
        }
    }

    val wallets=remember(state.allWallets) { state.allWallets.associateBy { it.userId } }
    val page=rememberBusinessWindow(state,Pair("users",query),
        cachedFiltered.map { com.example.data.repository.CustomerRow(it,wallets[it.id]) }) { source,cursor ->
        source.users(mapOf("q" to query),cursor)
    }
    val filtered=page.rows.map { it.user }
    val visibleWallets=remember(page.rows) { page.rows.associate { it.user.id to it.wallet } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AdminPanelHeader(if (choosingForCredit) "انتخاب مشتری برای شارژ" else "مشتریان", onBack)
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                SearchBar(query, { query = it.take(100) }, placeholder = "جستجوی نام، موبایل یا ایمیل")
                Spacer(Modifier.height(12.dp))
                if (!choosingForCredit) {
                    AdminPanelGroup {
                        onRegistrations?.let { AdminPanelRow("درخواست‌های عضویت", Icons.Outlined.PersonAdd, onClick = it) }
                        if (manager != null && JahanConfig.isConfigured && state.isOnline)
                            AdminPanelRow("ایجاد و بازیابی حساب", Icons.Outlined.Key) { showAssistance = true }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                if (!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
                if (page.loading || page.error != null) BusinessPageControls(page)
                if (filtered.isEmpty() && !page.loading && page.error == null)
                    Text("مشتری پیدا نشد.", style = ArianaTypography.Secondary, modifier = Modifier.padding(16.dp))
            }
            items(filtered, key = { it.id }, contentType = { "customer" }) { user ->
                val wallet = visibleWallets[user.id]
                val subtitle = listOfNotNull(user.phone.ifBlank { user.email }.takeIf { it.isNotBlank() },
                    if (user.role == UserRole.ADMIN) "مدیر" else null, if (!user.isActive) "مسدود" else null).joinToString(" • ")
                GroupedAdminItem(user == filtered.first(), user == filtered.last()) {
                    Row(Modifier.fillMaxWidth().clickable { onOpenUserDetail(user.id) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminGlyph(Icons.Outlined.Person)
                        Column(Modifier.weight(1f)) {
                            Text(user.fullName, style = ArianaTypography.BodyMedium)
                            if (subtitle.isNotBlank()) Text(subtitle, style = ArianaTypography.Caption)
                        }
                        if (wallet != null) Text(formatCurrencyAmount(wallet.balanceMinor, wallet.currency),
                            style = ArianaTypography.Caption, modifier = Modifier.widthIn(max = 106.dp))
                        Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(16.dp), tint = ArianaColors.TextSecondary)
                    }
                }
            }
            if (!page.loading && page.error == null && (page.page > 0 || page.next != null)) item { BusinessPageControls(page) }
        }
    }
}

@Composable
private fun GroupedAdminItem(first: Boolean, last: Boolean, content: @Composable () -> Unit) {
    val top = if (first) 17.dp else 0.dp
    val bottom = if (last) 17.dp else 0.dp
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(top, top, bottom, bottom), color = ArianaColors.Surface) {
        Column {
            content()
            if (!last) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = ArianaColors.Divider)
        }
    }
}

@Composable
private fun AdminGlyph(icon: ImageVector) {
    Box(Modifier.size(36.dp).background(Color(0xffeef4ff), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = ArianaColors.PrimaryBlue)
    }
}

@Composable
private fun CustomerHistory(state: ArianaAppUiState, customer: UserProfile, onOrder: ((String) -> Unit)?) {
    val window = rememberBusinessWindow(state, "history" to customer.id, state.allOrders.filter { it.userId == customer.id }) { source, cursor ->
        source.orders(mapOf("user_id" to customer.id), cursor)
    }
    Text(customer.fullName, style = ArianaTypography.CardTitle)
    BusinessPageControls(window)
    if (!window.loading && window.error == null && window.rows.isEmpty()) Text("هنوز سفارشی ثبت نشده است.")
    window.rows.forEach { order ->
        if (onOrder != null) OrderCard(order = order, onClick = { onOrder(order.id) })
        else Text(order.productTitle + " • " + order.status.persianLabel + " • " + formatCurrencyAmount(order.priceMinor, order.currency))
    }
}

@Composable
fun AdminUserDetailScreen(
    state: ArianaAppUiState,
    targetUserId: String,
    onBack: () -> Unit,
    onManualAdjustBalance: (
        amountMinor: Long, isCredit: Boolean, reference: String, notes: String,
        expectedCurrency: Currency, idempotencyKey: String, onSuccess: () -> Unit
    ) -> Unit,
    onToggleActive: (Boolean) -> Unit,
    onOrder: ((String) -> Unit)? = null,
    startCredit: Boolean = false
) {
    val cached=state.allUsers.firstOrNull { it.id==targetUserId }?.let {
        com.example.data.repository.CustomerRow(it,state.allWallets.firstOrNull { w->w.userId==targetUserId })
    }
    val detail=rememberBusinessWindow(state,Pair("customer",targetUserId),listOfNotNull(cached)) { source,cursor ->
        source.users(mapOf("id" to targetUserId),cursor)
    }
    val user=detail.rows.firstOrNull()?.user
    val wallet=detail.rows.firstOrNull()?.wallet
    var mode by rememberSaveable(targetUserId) { mutableStateOf(if (startCredit) "credit" else "profile") }
    var confirmToggle by remember(targetUserId) { mutableStateOf(false) }
    val leave: () -> Unit = {
        if (mode == "profile" || (mode == "credit" && startCredit)) onBack() else mode = "profile"
    }
    BackHandler(enabled = mode != "profile") { leave() }
    var amountText by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var draftCurrency by remember(targetUserId) { mutableStateOf<Currency?>(null) }
    val isCredit = true
    var localErr by remember { mutableStateOf<String?>(null) }
    var requestId by rememberSaveable(targetUserId) { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var submittedIntentHash by rememberSaveable(targetUserId) { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding().imePadding()
    ) {
        AdminPanelHeader(when (mode) {
            "credit" -> "شارژ دستی"
            "history" -> "سفارش‌های مشتری"
            "returns" -> "اصلاح یا برگشت اعتبار"
            else -> "پروفایل مشتری"
        }, leave)

        if (user == null || wallet == null) {
            Box(Modifier.padding(16.dp)) {
                if(detail.loading)LoadingState() else Column {
                    ErrorState(detail.error?:"کاربر یافت نشد.")
                    TextButton(onClick=detail::refresh){Text("تلاش دوباره")}
                }
            }
            return
        }

        if(mode=="returns"){
            var writing by remember { mutableStateOf(false) }
            key(targetUserId,wallet.currency) {
                TreasuryBook(wallet.currency,writing,customerId=targetUserId,customerName=user.fullName,changed={detail.refresh()}){writing=it}
            }
            return
        }
        val scroll = key(mode) { rememberScrollState() }
        Column(
            modifier = Modifier.verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) content@{
            if (mode == "history") {
                CustomerHistory(state, user, onOrder)
                return@content
            }
            val staleDraft = draftCurrency != null && draftCurrency != wallet.currency
            LaunchedEffect(wallet.currency) {
                if (staleDraft) {
                    amountText = ""
                    reference = ""
                    notes = ""
                    localErr = "ارز حساب تغییر کرده است. مبلغ و سند را دوباره بررسی کنید."
                }
                draftCurrency = wallet.currency
            }
            val available = !staleDraft && state.isOnline && !state.actionInProgress && !detail.loading &&
                detail.error == null && wallet.currency == user.currency && wallet.userId == targetUserId
            if (!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ArianaColors.SuccessSoft, modifier = Modifier.fillMaxWidth()) {
                    Text(state.actionMessage, color = ArianaColors.Success, modifier = Modifier.padding(12.dp))
                }
            }
            val err = localErr ?: state.actionError
            if (!err.isNullOrBlank()) {
                ErrorState(err)
            }

            if (mode == "profile") {
                AdminPanelGroup {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        ProfileAvatar(fullName = user.fullName, size = 56.dp)
                        Text(user.fullName, style = ArianaTypography.SectionHeading)
                        if (user.phone.isNotBlank()) Text(user.phone, style = ArianaTypography.Secondary)
                        if (user.email.isNotBlank()) Text(user.email, style = ArianaTypography.Secondary)
                        Text(if (user.isActive) "فعال" else "غیرفعال", style = ArianaTypography.BodyMedium,
                            color = if (user.isActive) ArianaColors.Success else ArianaColors.Error)
                    }
                    HorizontalDivider(color = ArianaColors.Divider)
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("موجودی", Modifier.weight(1f), style = ArianaTypography.Secondary)
                        Text(formatCurrencyAmount(wallet.balanceMinor, wallet.currency), style = ArianaTypography.CardTitle)
                    }
                }
                PrimaryButton(text = "شارژ دستی", enabled = available && user.isActive, onClick = { mode = "credit" })
                AdminPanelGroup {
                    AdminPanelRow("ویرایش یا برگشت اعتبار", Icons.Outlined.History) { mode = "returns" }
                    AdminPanelRow("تاریخچه سفارش‌ها", Icons.Outlined.History) { mode = "history" }
                    if (user.role == UserRole.CUSTOMER && state.isOnline) {
                        if (available && submittedIntentHash == null) {
                            AdminCurrencyChange(user, wallet, onChanged = {
                                amountText = ""
                                reference = ""
                                notes = ""
                                localErr = null
                                detail.refresh()
                            })
                        }
                        CustomerEvidence(targetUserId)
                        LegacyPhoneRecovery(targetUserId)
                    }
                }
                if (user.role != UserRole.ADMIN) {
                    SecondaryButton(text = if (user.isActive) "غیرفعال کردن حساب" else "فعال‌سازی مجدد حساب",
                        tint = if (user.isActive) ArianaColors.Error else ArianaColors.Success,
                        enabled = available, onClick = { confirmToggle = true })
                    if (confirmToggle) ConfirmationDialog(
                        title = if (user.isActive) "غیرفعال کردن حساب" else "فعال‌سازی مجدد حساب",
                        message = "تغییر وضعیت حساب «" + user.fullName + "» را تأیید می‌کنید؟",
                        confirmText = "تأیید", isDestructive = user.isActive,
                        onDismiss = { confirmToggle = false }, onConfirm = {
                            confirmToggle = false
                            if (available) onToggleActive(!user.isActive)
                        }
                    )
                }
                return@content
            }
            AdminPanelGroup {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(user.fullName, style = ArianaTypography.CardTitle)
                    Text("موجودی فعلی  " + formatCurrencyAmount(wallet.balanceMinor, wallet.currency), style = ArianaTypography.Secondary)
                    AmountInput(
                        value = amountText,
                        onValueChange = { amountText = it; localErr = null },
                        currency = wallet.currency,
                        label = "مبلغ"
                    )
                    AppTextField(
                        value = reference,
                        onValueChange = { reference = it; localErr = null },
                        label = "شماره سند",
                        placeholder = "مثال: CASH-KABUL-104", testTag="admin_credit_reference"
                    )
                    AppTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = "دلیل شارژ",
                        placeholder = "دریافت نقدی یا حواله بانکی...", testTag="admin_credit_note"
                    )
                    Text("مبلغ از صندوق " + wallet.currency.persianName + " به همین حساب منتقل می‌شود.", style = ArianaTypography.Secondary)
                    var confirming by remember(wallet.currency) { mutableStateOf(false) }
                    PrimaryButton(text="بررسی شارژ از صندوق",enabled=available && user.isActive && amountText.isNotBlank() && reference.isNotBlank() && notes.isNotBlank(),onClick={confirming=true})
                    if(confirming) AlertDialog(onDismissRequest={confirming=false},title={Text("تأیید انتقال از صندوق")},text={Text("مشتری: "+user.fullName+"\nمبلغ: "+amountText+" "+wallet.currency.symbolLabel+"\nمرجع: "+reference)},dismissButton={TextButton(onClick={confirming=false}){Text("انصراف")}},confirmButton={
                    PrimaryButton(
                        text = if (isCredit) "وصول پرداخت را تأیید می‌کنم" else "ثبت معامله اصلاحی",
                        enabled = available && user.isActive,
                        isLoading = state.actionInProgress,
                        onClick = {
                            confirming=false
                            val parsed = parseCurrencyInputToMinor(amountText, wallet.currency)
                            if (parsed == null) {
                                localErr = "مبلغ معتبر وارد کنید."
                            } else if (reference.trim().length < 2) {
                                localErr = "مرجع پرداخت را وارد کنید."
                            } else {
                                val cleanRef = reference.trim()
                                val cleanNotes = notes.trim()
                                val expected = wallet.currency
                                val intent = com.example.data.remote.adminBalanceIntentHash(
                                    targetUserId, parsed, isCredit, cleanRef, cleanNotes, expected.code
                                )
                                if (submittedIntentHash != null && submittedIntentHash != intent) {
                                    localErr = "اطلاعات درخواست قبلی تغییر کرده است. قبل از ثبت سند دیگر، وضعیت آن را در دفتر معاملات بررسی کنید."
                                } else {
                                    localErr = null
                                    submittedIntentHash = intent
                                    onManualAdjustBalance(parsed, isCredit, cleanRef, cleanNotes, expected, requestId) {
                                        mode = "profile"
                                        amountText = ""
                                        reference = ""
                                        notes = ""
                                        submittedIntentHash = null
                                        requestId = java.util.UUID.randomUUID().toString()
                                    }
                                }
                            }
                        }
                    )})
                }
            }
        }
    }
}

@Composable
fun AdminCatalogScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onSaveProduct: (ProductPackage) -> Unit,
    onSaveGame: (GameService) -> Unit,
    onSaveProvider: (TelecomProvider) -> Unit,
    onSaveCategory: (ServiceCategory) -> Unit,
    onSaveBanner: (Banner) -> Unit,
    @Suppress("UNUSED_PARAMETER") onDeleteBanner: (String) -> Unit,
    initialTab: Int = -1,
    onArchiveCatalog: (String, String, Boolean) -> Unit = { _, _, _ -> }
) {
    val tabs = listOf("بسته‌ها و قیمت", "بازی‌ها و خدمات", "اپراتورها", "دسته‌بندی‌ها", "بنرها")
    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    var query by rememberSaveable(selectedTab) { mutableStateOf("") }
    var trash by rememberSaveable(selectedTab) { mutableStateOf(false) }
    val filters = buildMap {
        if (query.isNotBlank()) put("q", query.trim())
        if (selectedTab < 2) put("is_archived", trash.toString())
    }
    val names = listOf("بسته", "بازی یا خدمت", "اپراتور", "دسته‌بندی", "بنر")
    var editingProduct by remember { mutableStateOf<ProductPackage?>(null) }
    var editingService by remember { mutableStateOf<GameService?>(null) }
    var editingProvider by remember { mutableStateOf<TelecomProvider?>(null) }
    var editingCategory by remember { mutableStateOf<ServiceCategory?>(null) }
    var editingBanner by remember { mutableStateOf<Banner?>(null) }
    var retirement by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val productsWindow = rememberCatalogWindow(state, "catalog_products", filters, enabled = selectedTab == 0)
    val gamesWindow = rememberCatalogWindow(state, "games", if (selectedTab == 1) filters else emptyMap(),
        enabled = selectedTab == 1 || selectedTab == 0 || editingBanner != null)
    val providersWindow = rememberCatalogWindow(state, "telecom_providers", if (selectedTab == 2) filters else emptyMap(),
        enabled = selectedTab == 2 || editingProduct != null)
    val categoriesWindow = rememberCatalogWindow(state, "categories", if (selectedTab == 3) filters else emptyMap(),
        enabled = selectedTab == 3 || selectedTab == 1)
    val bannersWindow = rememberCatalogWindow(state, "banners", filters, enabled = selectedTab == 4)
    val window = when (selectedTab) {
        0 -> productsWindow
        1 -> gamesWindow
        2 -> providersWindow
        3 -> categoriesWindow
        else -> bannersWindow
    }
    val productContext=state.withCatalogRows(productsWindow.rows)
    val catalogState=state.copy(
        products=productsWindow.rows.mapNotNull{it.product},
        games=if(selectedTab==1)gamesWindow.rows.mapNotNull{it.game} else (gamesWindow.rows.mapNotNull{it.game}+productContext.games).distinctBy{it.id},
        providers=if(selectedTab==2)providersWindow.rows.mapNotNull{it.provider} else (providersWindow.rows.mapNotNull{it.provider}+productContext.providers).distinctBy{it.id},
        categories=if(selectedTab==3)categoriesWindow.rows.mapNotNull{it.category} else (categoriesWindow.rows.mapNotNull{it.category}+productContext.categories).distinctBy{it.id},
        banners=bannersWindow.rows.mapNotNull{it.banner}
    )
    val canEdit = state.isOnline && !state.actionInProgress

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AdminPanelHeader(if (initialTab < 0) "مدیریت خدمات" else tabs[selectedTab], onBack)
        if (initialTab < 0) Box(Modifier.padding(horizontal = 16.dp)) {
            SegmentedControl(options = tabs, selectedIndex = selectedTab, onSelect = { selectedTab = it })
        }
        val entries = window.rows.filter { entry ->
            if (selectedTab == 0 && entry.product?.isArchived != trash) return@filter false
            if (selectedTab == 1 && entry.game?.isArchived != trash) return@filter false
            window.active || query.isBlank() || listOfNotNull(entry.product?.title, entry.game?.name, entry.provider?.persianName,
                entry.category?.title, entry.banner?.title).any { it.contains(query.trim(), true) }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                if (!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
                state.actionError?.let { ErrorState(it) }
                state.actionMessage?.let { Text(it, color = ArianaColors.Success, modifier = Modifier.padding(10.dp)) }
                if (selectedTab < 2) SegmentedControl(listOf("فهرست", "حذف‌شده‌ها"), if (trash) 1 else 0, onSelect = { trash = it == 1 })
                if (!trash) PrimaryButton(text = "+ افزودن " + names[selectedTab], enabled = canEdit, onClick = {
                    when (selectedTab) {
                        0 -> editingProduct = ProductPackage("", "", null, "", "", "PACKAGES", "", null, "", 0L,
                            0L, 0L, false, catalogState.products.size + 1, catalogVisible = false)
                        1 -> editingService = GameService("", "", "", "", "", "", "", ServiceType.GAME_TOPUP, true, false, false)
                        2 -> editingProvider = TelecomProvider("", "", "", "", 0xFF1769CDL, false)
                        3 -> editingCategory = ServiceCategory("", "", "", CategoryType.OTHER, catalogState.categories.size + 1, false)
                        4 -> editingBanner = Banner("", "", "", "", "", "", catalogState.banners.size + 1, false)
                    }
                })
                Spacer(Modifier.height(12.dp))
                if (selectedTab == 4) Text("پنج بنر فعال با کمترین شماره بالای کیف پول مشتری نمایش داده می‌شوند.", style = ArianaTypography.Secondary)
                if (selectedTab == 0 && !trash) CatalogSaleRate(canEdit) { productsWindow.refresh() }
                SearchBar(query, { query = it.take(100) }, placeholder = "جستجو در " + tabs[selectedTab])
                Spacer(Modifier.height(12.dp))
                if (window.loading || window.error != null) BusinessPageControls(window)
                else if (entries.isEmpty()) Text("موردی پیدا نشد.", style = ArianaTypography.Secondary, modifier = Modifier.padding(16.dp))
            }
            items(entries, key = { e ->
                selectedTab.toString() + "_" + when (selectedTab) {
                    0 -> e.product?.id
                    1 -> e.game?.id
                    2 -> e.provider?.id
                    3 -> e.category?.id
                    else -> e.banner?.id
                }
            }) { entry ->
                GroupedAdminItem(entry == entries.first(), entry == entries.last()) {
                    when (selectedTab) {
                        0 -> entry.product?.let { product ->
                            val status = when {
                                !product.catalogVisible -> "پنهان"
                                !product.isActive -> "فروش بسته"
                                else -> "فعال"
                            }
                            val price = Currency.entries.mapNotNull { currency ->
                                product.priceFor(currency).takeIf { it > 0L }?.let { formatCurrencyAmount(it, currency) }
                            }.joinToString(" • ")
                            val detail = listOfNotNull(entry.provider?.persianName, product.validityLabel, price)
                                .filter { it.isNotBlank() }.joinToString(" • ")
                            CatalogLine(product.title, detail, Icons.Outlined.Inventory2, status, canEdit,
                                canArchive = true, archiveLabel = if (trash) "بازیابی" else "حذف", tag = "edit_" + product.id,
                                onEdit = { if (trash) retirement = product.title to { onArchiveCatalog("products", product.id, false) } else editingProduct = product },
                                onArchive = { retirement = product.title to { onArchiveCatalog("products", product.id, !trash) } })
                        }
                        1 -> entry.game?.let { game ->
                            CatalogLine(game.name, game.serviceType.persianLabel, Icons.Outlined.SportsEsports,
                                when { !game.isActive -> "غیرفعال"; game.isPopular -> "صفحه اصلی"; else -> "فقط خدمات" }, canEdit, true, archiveLabel = if (trash) "بازیابی" else "حذف",
                                onEdit = { if (trash) retirement = game.name to { onArchiveCatalog("games", game.id, false) } else editingService = game },
                                onArchive = { retirement = game.name to { onArchiveCatalog("games", game.id, !trash) } })
                        }
                        2 -> entry.provider?.let { provider ->
                            CatalogLine(provider.persianName, provider.code, Icons.Outlined.SignalCellularAlt,
                                if (provider.isActive) "" else "غیرفعال", canEdit, provider.isActive,
                                onEdit = { editingProvider = provider },
                                onArchive = { retirement = provider.persianName to { onSaveProvider(provider.copy(isActive = false)) } })
                        }
                        3 -> entry.category?.let { category ->
                            CatalogLine(category.title, "", Icons.Outlined.Category, if (category.isActive) "" else "غیرفعال",
                                canEdit, category.isActive, onEdit = { editingCategory = category },
                                onArchive = { retirement = category.title to { onSaveCategory(category.copy(isActive = false)) } })
                        }
                        4 -> entry.banner?.let { banner ->
                            CatalogLine(banner.title.replace("\n", " "), banner.subtitle, Icons.Outlined.Photo,
                                if (banner.isActive) "ترتیب " + banner.sortOrder else "غیرفعال", canEdit, banner.isActive,
                                onEdit = { editingBanner = banner },
                                onArchive = { retirement = banner.title to { onSaveBanner(banner.copy(isActive = false)) } })
                        }
                    }
                }
            }
            if (!window.loading && window.error == null && (window.page > 0 || window.next != null))
                item { BusinessPageControls(window) }
        }
    }

    editingProduct?.let { product ->
        CatalogProductEditor(product, catalogState.games, catalogState.providers, canEdit,
            onDismiss = { editingProduct = null },
            onSave = { updated -> editingProduct = null; onSaveProduct(updated) },
            selectorControls = {
                CatalogPages("خدمات", gamesWindow)
                CatalogPages("اپراتورها", providersWindow)
            },
            guided = true
        )
    }
    editingService?.let { service ->
        CatalogServiceEditor(service, catalogState.categories, canEdit,
            onDismiss = { editingService = null },
            onSave = { updated -> editingService = null; onSaveGame(updated) },
            selectorControls = { CatalogPages("دسته‌بندی‌ها", categoriesWindow) }
        )
    }
    editingProvider?.let { provider ->
        CatalogProviderEditor(provider, canEdit,
            onDismiss = { editingProvider = null },
            onSave = { updated -> editingProvider = null; onSaveProvider(updated) }
        )
    }
    editingCategory?.let { category ->
        CatalogCategoryEditor(category, canEdit,
            onDismiss = { editingCategory = null },
            onSave = { updated -> editingCategory = null; onSaveCategory(updated) }
        )
    }
    editingBanner?.let { banner ->
        CatalogBannerEditor(banner, catalogState.games, canEdit,
            onDismiss = { editingBanner = null },
            onSave = { updated -> editingBanner = null; onSaveBanner(updated) },
            selectorControls = { CatalogPages("خدمات", gamesWindow) }
        )
    }
    retirement?.let { (name, retire) ->
        val action = if (trash) "بازیابی" else if (selectedTab < 2) "حذف" else "بایگانی"
        ConfirmationDialog(
            title = action,
            message = if (trash) "«$name» به‌صورت غیرفعال به فهرست برگردد؟" else "«$name» از فروشگاه کنار گذاشته می‌شود. بسته‌ها و بنرهای وابسته هم ممکن است غیرفعال شوند. سوابق سفارش‌ها محفوظ‌اند و هر مورد را می‌توانید جداگانه دوباره فعال کنید.",
            confirmText = action,
            onConfirm = { retirement = null; if (canEdit) retire() },
            onDismiss = { retirement = null },
            isDestructive = true,
        )
    }
}

@Composable
private fun CatalogPages(label: String, window: BusinessWindow<*>) {
    if (window.active && (window.page > 0 || window.next != null || window.loading || window.error != null)) {
        Text(label, style = ArianaTypography.Secondary)
        BusinessPageControls(window)
    }
}

@Composable
private fun CatalogLine(
    title: String, detail: String, image: ImageVector, status: String, enabled: Boolean,
    canArchive: Boolean, tag: String = "", archiveLabel: String = "بایگانی", onEdit: () -> Unit, onArchive: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().testTag(tag).clickable(enabled = enabled, onClick = onEdit)
        .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        AdminGlyph(image)
        Column(Modifier.weight(1f)) {
            Text(title, style = ArianaTypography.BodyMedium)
            if (detail.isNotBlank()) Text(detail, style = ArianaTypography.Caption)
        }
        if (status.isNotEmpty()) Text(status, style = ArianaTypography.Caption, color =
            if (status == "فعال") ArianaColors.Success else ArianaColors.TextSecondary,
            modifier = Modifier.background(ArianaColors.Background, RoundedCornerShape(8.dp)).padding(5.dp))
        Box {
            IconButton(onClick = { menu = true }, enabled = enabled) {
                Icon(Icons.Outlined.MoreVert, "گزینه‌های " + title, tint = ArianaColors.TextSecondary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (archiveLabel != "بازیابی") DropdownMenuItem(text = { Text("ویرایش") }, onClick = { menu = false; onEdit() }, enabled = enabled)
                DropdownMenuItem(text = { Text(archiveLabel) }, onClick = { menu = false; onArchive() }, enabled = enabled && canArchive)
            }
        }
    }
}

@Composable
fun AdminBroadcastAndSettingsScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onSendBroadcast: (title: String, body: String) -> Unit,
    onSaveSettings: (AppSettings) -> Unit,
    section: String = "all"
) {
    var notifTitle by remember { mutableStateOf("") }
    var notifBody by remember { mutableStateOf("") }
    var supportPhone by remember(state.settings) { mutableStateOf(state.settings.supportPhone) }
    var supportTelegram by remember(state.settings) { mutableStateOf(state.settings.supportTelegram) }
    var supportEmail by remember(state.settings) { mutableStateOf(state.settings.supportEmail) }
    var paymentInst by remember(state.settings) { mutableStateOf(state.settings.paymentInstructions) }
    var receiptEnabled by remember(state.settings) { mutableStateOf(state.settings.receiptUploadEnabled) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        AdminPanelHeader(when (section) {
            "security" -> "امنیت حساب"
            "announcements" -> "ارسال اعلان"
            "settings" -> "تنظیمات عمومی"
            else -> "اعلان‌ها و تنظیمات سیستم"
        }, onBack)

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) settingsBody@{
            if (section == "security" || section == "all") ManagerPasswordSettings()
            if (section == "security") return@settingsBody
            state.actionError?.let { ErrorState(it) }
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ArianaColors.SuccessSoft, modifier = Modifier.fillMaxWidth()) {
                    Text(state.actionMessage, color = ArianaColors.Success, modifier = Modifier.padding(12.dp))
                }
            }

            if (section == "announcements" || section == "all") Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    var review by remember { mutableStateOf(false) }
                    Text("گیرندگان", style = ArianaTypography.Secondary)
                    Text("همه مشتریان", style = ArianaTypography.CardTitle)
                    AppTextField(value = notifTitle, onValueChange = { notifTitle = it }, label = "عنوان اعلان")
                    AppTextField(value = notifBody, onValueChange = { notifBody = it }, label = "متن پیام", singleLine = false)
                    PrimaryButton(text = "پیش‌نمایش اعلان",
                        enabled = state.isOnline && !state.actionInProgress && notifTitle.isNotBlank() && notifBody.isNotBlank(),
                        onClick = { review = true })
                    if (review) ConfirmationDialog(title = "ارسال به همه مشتریان",
                        message = notifTitle + "\n" + notifBody, confirmText = "ارسال اعلان", onDismiss = { review = false },
                        onConfirm = {
                            review = false
                            if (state.isOnline && !state.actionInProgress) {
                                onSendBroadcast(notifTitle, notifBody)
                                notifTitle = ""
                                notifBody = ""
                            }
                        }, isDestructive = false)
                }
            }

            if (section == "settings" || section == "all") Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("تنظیمات عمومی سیستم و پشتیبانی", style = ArianaTypography.SectionHeading)
                    AppTextField(value = supportPhone, onValueChange = { supportPhone = it }, label = "شماره تماس پشتیبانی")
                    AppTextField(value = supportTelegram, onValueChange = { supportTelegram = it }, label = "آیدی تلگرام پشتیبانی")
                    AppTextField(value = supportEmail, onValueChange = { supportEmail = it }, label = "ایمیل پشتیبانی")
                    AppTextField(value = paymentInst, onValueChange = { paymentInst = it }, label = "دستورالعمل پرداخت شارژ", singleLine = false)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("پیوست تصویر رسید", Modifier.weight(1f), style = ArianaTypography.BodyMedium)
                        Switch(checked = receiptEnabled, onCheckedChange = { receiptEnabled = it })
                    }
                    PrimaryButton(
                        text = "ذخیره تنظیمات",
                        enabled = state.isOnline && !state.actionInProgress,
                        onClick = {
                            onSaveSettings(
                                state.settings.copy(
                                    supportPhone = supportPhone,
                                    supportTelegram = supportTelegram,
                                    supportEmail = supportEmail,
                                    paymentInstructions = paymentInst,
                                    receiptUploadEnabled = receiptEnabled
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}
