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
import androidx.compose.ui.focus.focusRequester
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
    onOpenUserDetail: (String) -> Unit
) {
    val manager = (state.authState as? AuthUiState.Authenticated)?.user
        ?.takeIf { it.role == UserRole.ADMIN && it.isActive }
    var showAssistance by remember(manager?.id) { mutableStateOf(false) }
    if (showAssistance && manager != null && state.isOnline && JahanConfig.isConfigured) {
        val operator = remember(manager.id) { AccountAssistanceOperator(manager.id) }
        AdminAccountAssistanceDialog(operator = operator, onClose = { showAssistance = false })
    }
    LaunchedEffect(state.isOnline) { if (!state.isOnline) showAssistance = false }

    var query by remember { mutableStateOf("") }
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
        AppHeader(title = "تمام کاربران", showBack = true, onBack = onBack)

        Column(Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            SearchBar(query = query, onQueryChange = { query = it }, placeholder = "جستجوی نام، موبایل یا ایمیل...")
            if (manager != null && JahanConfig.isConfigured) {
                OutlinedButton(
                    onClick = { showAssistance = true },
                    enabled = state.isOnline,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text("درخواست‌های ایجاد و بازیابی حساب") }
            }
            Spacer(Modifier.height(12.dp))
        }

        BusinessPageControls(page)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            
            items(filtered, key = { it.id }, contentType = { "customer" }) { user ->
                val wallet = visibleWallets[user.id]
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onOpenUserDetail(user.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = ArianaColors.Surface,
                    border = BorderStroke(1.dp, ArianaColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProfileAvatar(fullName = user.fullName, size = 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(user.fullName, style = ArianaTypography.CardTitle)
                                if (user.role == UserRole.ADMIN) {
                                    Text("مدیر", style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryBlue, fontWeight = FontWeight.Bold))
                                }
                                if (!user.isActive) {
                                    Text("مسدود", style = ArianaTypography.Caption.copy(color = ArianaColors.Error, fontWeight = FontWeight.Bold))
                                }
                            }
                            Text(user.phone, style = ArianaTypography.Secondary)
                        }
                        if (wallet != null) {
                            Text(
                                text = formatCurrencyAmount(wallet.balanceMinor, wallet.currency),
                                style = ArianaTypography.BodyMedium.copy(color = ArianaColors.PrimaryBlue, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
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
    onToggleActive: (Boolean) -> Unit
) {
    val cached=state.allUsers.firstOrNull { it.id==targetUserId }?.let {
        com.example.data.repository.CustomerRow(it,state.allWallets.firstOrNull { w->w.userId==targetUserId })
    }
    val detail=rememberBusinessWindow(state,Pair("customer",targetUserId),listOfNotNull(cached)) { source,cursor ->
        source.users(mapOf("id" to targetUserId),cursor)
    }
    val user=detail.rows.firstOrNull()?.user
    val wallet=detail.rows.firstOrNull()?.wallet
    val amountFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var amountText by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var isCredit by remember { mutableStateOf(true) }
    var localErr by remember { mutableStateOf<String?>(null) }
    var requestId by rememberSaveable(targetUserId) { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var submittedIntentHash by rememberSaveable(targetUserId) { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        AppHeader(title = "جزئیات و شارژ دستی کاربر", showBack = true, onBack = onBack)

        if (user == null || wallet == null) {
            Box(Modifier.padding(16.dp)) {
                if(detail.loading)LoadingState() else Column {
                    ErrorState(detail.error?:"کاربر یافت نشد.")
                    TextButton(onClick=detail::refresh){Text("تلاش دوباره")}
                }
            }
            return
        }

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (user.role == UserRole.CUSTOMER) LegacyPhoneRecovery(targetUserId)
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ArianaColors.SuccessSoft, modifier = Modifier.fillMaxWidth()) {
                    Text(state.actionMessage, color = ArianaColors.Success, modifier = Modifier.padding(12.dp))
                }
            }
            val err = localErr ?: state.actionError
            if (!err.isNullOrBlank()) {
                ErrorState(err)
            }

            BalanceCard(
                balanceMinor = wallet.balanceMinor,
                currency = wallet.currency,
                onAddBalanceClick = { amountFocus.requestFocus() }
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(user.fullName, style = ArianaTypography.SectionHeading)
                    Text("شماره موبایل: ${user.phone}", style = ArianaTypography.Secondary)
                    Text("واحد پولی حساب: ${wallet.currency.persianName} (${wallet.currency.code})", style = ArianaTypography.Secondary)
                    Text("وضعیت حساب: ${if (user.isActive) "فعال" else "غیرفعال شده"}", style = ArianaTypography.Secondary)
                    if (user.role != UserRole.ADMIN) {
                        Spacer(Modifier.height(4.dp))
                        SecondaryButton(
                            text = if (user.isActive) "غیرفعال کردن حساب کاربر" else "فعال‌سازی مجدد حساب",
                            tint = if (user.isActive) ArianaColors.Error else ArianaColors.Success,
                            enabled = state.isOnline,
                            onClick = { onToggleActive(!user.isActive) }
                        )
                    }
                }
            }

            // Manual Balance Charge / Adjustment Form
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("ثبت سند مالی و شارژ دستی موجودی", style = ArianaTypography.SectionHeading)
                    Text("تخصیص از صندوق همین ارز. برای برگشت، سند اصلی را در صندوق انتخاب کنید.")
                    AmountInput(
                        modifier = Modifier.focusRequester(amountFocus),
                        value = amountText,
                        onValueChange = { amountText = it; localErr = null },
                        currency = wallet.currency,
                        label = "مبلغ"
                    )
                    AppTextField(
                        value = reference,
                        onValueChange = { reference = it; localErr = null },
                        label = "مرجع پرداخت (Payment Reference)",
                        placeholder = "مثال: CASH-KABUL-104", testTag="admin_credit_reference"
                    )
                    AppTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = "توضیحات سند مالی",
                        placeholder = "دریافت نقدی یا حواله بانکی...", testTag="admin_credit_note"
                    )
                    var confirming by remember { mutableStateOf(false) }
                    PrimaryButton(text="بررسی شارژ از صندوق",enabled=state.isOnline && amountText.isNotBlank() && reference.isNotBlank() && notes.isNotBlank(),onClick={confirming=true})
                    if(confirming) AlertDialog(onDismissRequest={confirming=false},title={Text("تأیید انتقال از صندوق")},text={Text("مشتری: "+user.fullName+"\nمبلغ: "+amountText+" "+wallet.currency.symbolLabel+"\nمرجع: "+reference)},dismissButton={TextButton(onClick={confirming=false}){Text("انصراف")}},confirmButton={
                    PrimaryButton(
                        text = if (isCredit) "وصول پرداخت را تأیید می‌کنم" else "ثبت معامله اصلاحی",
                        enabled = state.isOnline,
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
    @Suppress("UNUSED_PARAMETER") onDeleteBanner: (String) -> Unit
) {
    val tabs = listOf("بسته‌ها و قیمت", "بازی‌ها و خدمات", "اپراتورها", "دسته‌بندی‌ها", "بنرها")
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingProduct by remember { mutableStateOf<ProductPackage?>(null) }
    var editingService by remember { mutableStateOf<GameService?>(null) }
    var editingProvider by remember { mutableStateOf<TelecomProvider?>(null) }
    var editingCategory by remember { mutableStateOf<ServiceCategory?>(null) }
    var editingBanner by remember { mutableStateOf<Banner?>(null) }
    var retirement by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val productsWindow=rememberCatalogWindow(state,"catalog_products",enabled=selectedTab==0)
    val gamesWindow=rememberCatalogWindow(state,"games",enabled=selectedTab==1||editingProduct!=null)
    val providersWindow=rememberCatalogWindow(state,"telecom_providers",enabled=selectedTab==2||editingProduct!=null)
    val categoriesWindow=rememberCatalogWindow(state,"categories",enabled=selectedTab==3||editingService!=null)
    val bannersWindow=rememberCatalogWindow(state,"banners",enabled=selectedTab==4)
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
        AppHeader(title = "مدیریت محصولات و کاتالوگ", showBack = true, onBack = onBack)

        Column(Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            SegmentedControl(options = tabs, selectedIndex = selectedTab, onSelect = { selectedTab = it })
            Spacer(Modifier.height(10.dp))
            state.actionError?.let { message ->
                ErrorState(message = message)
                Spacer(Modifier.height(8.dp))
            }
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ArianaColors.SuccessSoft, modifier = Modifier.fillMaxWidth()) {
                    Text(state.actionMessage, color = ArianaColors.Success, modifier = Modifier.padding(10.dp))
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        BusinessPageControls(when(selectedTab){0->productsWindow;1->gamesWindow;2->providersWindow;3->categoriesWindow;else->bannersWindow})
        LazyColumn(
            contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    item {
                        SecondaryButton(
                            text = "+ افزودن بسته جدید",
                            enabled = canEdit && catalogState.games.isNotEmpty(),
                            onClick = {
                                editingProduct = ProductPackage(
                                    id = "",
                                    gameId = "",
                                    providerId = null,
                                    title = "",
                                    subtitle = "",
                                    tabGroup = "PACKAGES",
                                    amountLabel = "",
                                    validityLabel = null,
                                    description = "",
                                    priceAfn = 0L,
                                    priceUsdMinor = 0L,
                                    priceToman = 0L,
                                    isActive = false,
                                    sortOrder = catalogState.products.size + 1
                                )
                            }
                        )
                    }
                    items(catalogState.products, key = { it.id }) { product ->
                        if(canEdit) DocumentedCost(product=product.id)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(product.title, style = ArianaTypography.CardTitle, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { editingProduct = product }, enabled = canEdit, modifier=Modifier.testTag("edit_"+product.id)) {
                                        Text("ویرایش بسته", color = ArianaColors.PrimaryBlue)
                                    }
                                    CatalogArchiveButton(canEdit && (product.isActive || product.catalogVisible)) {
                                        retirement = product.title to { onSaveProduct(product.copy(isActive = false, catalogVisible = false)) }
                                    }
                                }
                                val operator = catalogState.providers.firstOrNull { it.id == product.providerId }?.persianName
                                val details = listOfNotNull(operator, product.validityLabel?.takeIf { it.isNotBlank() }).joinToString(" • ")
                                if (details.isNotBlank()) Text(details, style = ArianaTypography.Caption)
                                Text(
                                    text = "AFN: ${formatCurrencyAmount(product.priceAfn, Currency.AFN)} | USD: ${formatCurrencyAmount(product.priceUsdMinor, Currency.USD)} | TOMAN: ${formatCurrencyAmount(product.priceToman, Currency.TOMAN)}",
                                    style = ArianaTypography.Caption
                                )
                                Text(
                                    text = when {
                                        product.isActive && product.catalogVisible -> "نمایش به مشتری • فروش فعال"
                                        product.catalogVisible -> "نمایش به مشتری • فروش غیرفعال"
                                        else -> "پنهان • فروش غیرفعال"
                                    },
                                    style = ArianaTypography.Caption.copy(color = if (product.isActive) ArianaColors.Success else ArianaColors.TextSecondary)
                                )
                            }
                        }
                    }
                }
                1 -> {
                    item { SecondaryButton(text = "+ افزودن بازی یا خدمت", enabled = canEdit && catalogState.categories.any { it.isActive }, onClick = {
                        editingService = GameService("", "", "", "", "", "", "", ServiceType.GAME_TOPUP, true, false, false)
                    }) }
                    items(catalogState.games, key = { it.id }) { game ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(game.name, style = ArianaTypography.CardTitle)
                                    Text(game.description, style = ArianaTypography.Secondary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editingService = game }, enabled = canEdit) {
                                        Text("ویرایش")
                                    }
                                    CatalogArchiveButton(canEdit && game.isActive) {
                                        retirement = game.name to { onSaveGame(game.copy(isActive = false)) }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    item { SecondaryButton(text = "+ افزودن اپراتور", enabled = canEdit, onClick = {
                        editingProvider = TelecomProvider("", "", "", "", 0xFF1769CDL, false)
                    }) }
                    items(catalogState.providers, key = { it.id }) { prov ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(prov.persianName, style = ArianaTypography.CardTitle)
                                    Text("کد: ${prov.code}", style = ArianaTypography.Caption)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editingProvider = prov }, enabled = canEdit) {
                                        Text("ویرایش")
                                    }
                                    CatalogArchiveButton(canEdit && prov.isActive) {
                                        retirement = prov.persianName to { onSaveProvider(prov.copy(isActive = false)) }
                                    }
                                }
                            }
                        }
                    }
                }
                3 -> {
                    item { SecondaryButton(text = "+ افزودن دسته‌بندی", enabled = canEdit, onClick = {
                        editingCategory = ServiceCategory("", "", "", CategoryType.OTHER, catalogState.categories.size + 1, false)
                    }) }
                    items(catalogState.categories, key = { it.id }) { cat ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(cat.title, style = ArianaTypography.CardTitle, modifier = Modifier.weight(1f))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editingCategory = cat }, enabled = canEdit) {
                                        Text("ویرایش")
                                    }
                                    CatalogArchiveButton(canEdit && cat.isActive) {
                                        retirement = cat.title to { onSaveCategory(cat.copy(isActive = false)) }
                                    }
                                }
                            }
                        }
                    }
                }
                4 -> {
                    item {
                        SecondaryButton(
                            text = "+ افزودن بنر جدید",
                            enabled = canEdit,
                            onClick = { editingBanner = Banner("", "", "", "", "", "", catalogState.banners.size + 1, false) }
                        )
                    }
                    items(catalogState.banners, key = { it.id }) { ban ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(ban.title.replace("\n", " "), style = ArianaTypography.CardTitle)
                                    Text(ban.subtitle, style = ArianaTypography.Secondary)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editingBanner = ban }, enabled = canEdit) { Text("ویرایش") }
                                    CatalogArchiveButton(canEdit && ban.isActive) {
                                        retirement = ban.title to { onSaveBanner(ban.copy(isActive = false)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingProduct?.let { product ->
        CatalogProductEditor(product, catalogState.games, catalogState.providers, canEdit,
            onDismiss = { editingProduct = null },
            onSave = { updated -> editingProduct = null; onSaveProduct(updated) },
            selectorControls = { Text("خدمات برای انتخاب");BusinessPageControls(gamesWindow);Text("اپراتورها برای انتخاب");BusinessPageControls(providersWindow) }
        )
    }
    editingService?.let { service ->
        CatalogServiceEditor(service, catalogState.categories, canEdit,
            onDismiss = { editingService = null },
            onSave = { updated -> editingService = null; onSaveGame(updated) },
            selectorControls = { BusinessPageControls(categoriesWindow) }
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
            onSave = { updated -> editingBanner = null; onSaveBanner(updated) }
        )
    }
    retirement?.let { (name, retire) ->
        ConfirmationDialog(
            title = "بایگانی",
            message = "«$name» از فروشگاه کنار گذاشته می‌شود. بسته‌ها و بنرهای وابسته هم ممکن است غیرفعال شوند. سوابق سفارش‌ها محفوظ‌اند و هر مورد را می‌توانید جداگانه دوباره فعال کنید.",
            confirmText = "بایگانی",
            onConfirm = { retirement = null; if (canEdit) retire() },
            onDismiss = { retirement = null },
            isDestructive = true,
        )
    }
}

@Composable
fun AdminBroadcastAndSettingsScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onSendBroadcast: (title: String, body: String) -> Unit,
    onSaveSettings: (AppSettings) -> Unit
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
        AppHeader(title = "اعلان‌ها و تنظیمات سیستم", showBack = true, onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ManagerPasswordSettings()
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ArianaColors.SuccessSoft, modifier = Modifier.fillMaxWidth()) {
                    Text(state.actionMessage, color = ArianaColors.Success, modifier = Modifier.padding(12.dp))
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("ارسال اعلان همگانی به مشتریان", style = ArianaTypography.SectionHeading)
                    AppTextField(value = notifTitle, onValueChange = { notifTitle = it }, label = "عنوان اعلان")
                    AppTextField(value = notifBody, onValueChange = { notifBody = it }, label = "متن پیام", singleLine = false)
                    PrimaryButton(
                        text = "ارسال اعلان",
                        enabled = state.isOnline,
                        onClick = {
                            onSendBroadcast(notifTitle, notifBody)
                            notifTitle = ""
                            notifBody = ""
                        }
                    )
                }
            }

            Surface(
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
                        Text("فعال بودن آپلود تصویر رسید", style = ArianaTypography.BodyMedium)
                        Switch(checked = receiptEnabled, onCheckedChange = { receiptEnabled = it })
                    }
                    SecondaryButton(
                        text = "ذخیره تنظیمات سیستم",
                        enabled = state.isOnline,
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
