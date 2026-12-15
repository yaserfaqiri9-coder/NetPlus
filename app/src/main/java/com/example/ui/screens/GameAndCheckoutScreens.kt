package com.example.ui.screens
import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Reference Image 2 Middle — Game Details & UC Packages
 */
@Composable
fun GameDetailsScreen(
    state: ArianaAppUiState,
    gameId: String,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBuyPackage: (ProductPackage) -> Unit
) {
    val gameWindow=rememberCatalogWindow(state,"games",mapOf("id" to gameId))
    val game=gameWindow.rows.firstOrNull{it.game?.id==gameId}?.game
    var selectedTab by remember { mutableIntStateOf(0) }
    if (game == null) {
        Column(modifier = Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
            AppHeader(title = "جزئیات بازی", showBack = true, onBack = onBack)
            Box(Modifier.padding(16.dp)) {
                if(gameWindow.loading) LoadingState() else ErrorState(message = "بازی مورد نظر یافت نشد.")
                if(gameWindow.error!=null)BusinessPageControls(gameWindow)
            }
        }
        return
    }

    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    val packageWindow=rememberCatalogWindow(state,"catalog_products",mapOf("game_id" to gameId,"visible" to "true",
        "tab_group" to if(selectedTab==1)"VARIETY" else "PACKAGES"),enabled=selectedTab<2)
    val pageState=state.withCatalogRows(packageWindow.rows)
    val activeProviderIds = pageState.providers.filter { it.isActive }.map { it.id }.toSet()
    val packages = remember(pageState.products, gameId, game.isActive) {
        pageState.products.filter { game.isActive && it.gameId == gameId && it.isVisibleInCatalog() }
            .sortedBy { it.sortOrder }
    }
    val packageTabLabel = if (game.id == "game_pubg") "بسته‌های UC" else "بسته‌ها"
    val tabs = listOf(packageTabLabel, "متنوع", "اطلاعات بازی")
    var tabMenu by remember { mutableStateOf(false) }
    if(tabMenu) ReferenceDialog("بخش‌ها", { tabMenu = false }) {
        tabs.forEachIndexed { index, label ->
            TextButton(onClick = { selectedTab = index; tabMenu = false }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        }
    }

    val displayedPackages = when (selectedTab) {
        0 -> packages.filter { it.tabGroup == "PACKAGES" }
        1 -> packages.filter { it.tabGroup == "VARIETY" }
        else -> emptyList()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            GameHeroImage(
                game = game,
                isFavorite = game.id in state.favoriteGameIds,
                onBack = onBack,
                onToggleFavorite = onToggleFavorite
            )
            Spacer(Modifier.height(16.dp))
        }

        if (!state.isOnline) {
            item {
                OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
            }
        }

        item {
            Box(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tabs[selectedTab], style = ArianaTypography.SectionHeading, modifier = Modifier.weight(1f))
                    TextButton(onClick = { tabMenu = true }, modifier = Modifier.size(32.dp), contentPadding = PaddingValues(0.dp)) { Text("⋯") }
                }
            }
            Spacer(Modifier.height(9.dp))
        }

        if(selectedTab<2)item { BusinessPageControls(packageWindow) }
        if (selectedTab == 2) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArianaSpacing.ScreenHorizontal),
                    shape = RoundedCornerShape(20.dp),
                    color = ArianaColors.Surface,
                    border = BorderStroke(1.dp, ArianaColors.Border)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("راهنمای خرید ${game.name}", style = ArianaTypography.SectionHeading)
                        Text(
                            text = "۱. بسته مورد نظر خود را انتخاب کنید.\n۲. شناسه دقیق بازیکن (Player ID) را وارد نمایید (هرگز رمز عبور بازی درخواست نمی‌شود).\n۳. مبلغ بسته از کیف پول شما کسر شده و سفارش توسط تیم جهان نت انجام می‌شود.",
                            style = ArianaTypography.Body.copy(color = ArianaColors.TextSecondary, lineHeight = 23.sp)
                        )
                    }
                }
            }
        } else if (displayedPackages.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
                    EmptyState(
                        title = "بسته‌ای موجود نیست",
                        subtitle = "در این بخش هنوز بسته‌ای تعریف نشده است."
                    )
                }
            }
        } else {
            items(displayedPackages, key = { it.id }) { product ->
                Box(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp)) {
                    val allowed = product.isAvailableForPurchase(currency, game, activeProviderIds)
                    ProductPackageCard(
                        product = product,
                        currency = currency,
                        onBuyClick = { if (allowed && state.isOnline) onBuyPackage(product) },
                        buyEnabled = state.isOnline,
                        saleAvailable = allowed
                    )
                }
            }
        }
    }
}

@Composable
fun CheckoutScreen(
    state: ArianaAppUiState,
    productId: String,
    customAmountMinor: Long?,
    initialRecipient: String?,
    onBack: () -> Unit,
    onConfirmOrder: (recipientId: String, notes: String, idempotencyKey: String, expectedCurrency: Currency, expectedPriceMinor: Long) -> Unit,
    onCharge: (() -> Unit)? = null
) {
    val productWindow=rememberCatalogWindow(state,"catalog_products",mapOf("id" to productId))
    val pageState=state.withCatalogRows(productWindow.rows)
    val product=pageState.products.firstOrNull{it.id==productId}
    val game=product?.let{p->pageState.games.firstOrNull{it.id==p.gameId}}
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    val balanceMinor = state.wallet?.balanceMinor ?: 0L

    val checkoutScope = rememberCoroutineScope()
    var savingDraft by remember { mutableStateOf(false) }
    val draft=remember(user?.id,productId,customAmountMinor){user?.let { com.example.data.remote.JahanApi.pendingPurchase(it.id) }?.takeIf{it.product==productId && it.custom==customAmountMinor}}
    var recipientId by rememberSaveable { mutableStateOf(draft?.recipient ?: initialRecipient ?: "") }
    var notes by rememberSaveable { mutableStateOf(draft?.notes.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val idempotencyKey = rememberSaveable(productId, customAmountMinor) { draft?.key ?: UUID.randomUUID().toString() }
    // A retry after a network interruption must retain the exact approved quote.
    var firstQuotePrice by rememberSaveable(productId, customAmountMinor) { mutableStateOf<Long?>(draft?.takeIf{it.submitted}?.price) }
    var firstQuoteCurrency by rememberSaveable(productId, customAmountMinor) { mutableStateOf<String?>(draft?.takeIf{it.submitted}?.currency) }
    var firstRecipient by rememberSaveable(productId, customAmountMinor) { mutableStateOf<String?>(draft?.recipient) }
    var firstNotes by rememberSaveable(productId, customAmountMinor) { mutableStateOf<String?>(draft?.notes) }

    if (product == null || game == null) {
        Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
            AppHeader(title = "تأیید سفارش", showBack = true, onBack = onBack)
            Box(Modifier.padding(16.dp)) { if(productWindow.loading)LoadingState() else ErrorState("محصول یافت نشد.") }
            if(productWindow.error!=null)BusinessPageControls(productWindow)
        }
        return
    }

    LaunchedEffect(state.actionError) {
        if(state.actionError!=null && user!=null && state.backendMode==com.example.data.repository.BackendMode.LiveSupabase &&
            com.example.data.remote.JahanApi.pendingPurchase(user.id)==null) {
            firstQuotePrice=null;firstQuoteCurrency=null;firstRecipient=null;firstNotes=null
        }
    }
    val finalPriceMinor = customAmountMinor?.takeIf { it > 0L } ?: product.priceFor(currency)
    val visiblePrice = firstQuotePrice ?: finalPriceMinor
    val quoteCurrency = firstQuoteCurrency?.let { Currency.fromCode(it) } ?: currency
    val hasEnoughBalance = balanceMinor >= visiblePrice
    val isRetry = firstQuotePrice != null
    val canPlaceNew = product.isAvailableForPurchase(
        currency, game, pageState.providers.filter { it.isActive }.map { it.id }.toSet()
    )
    val needsPlayerId = game.requiresPlayerId && game.serviceType !in listOf(ServiceType.MOBILE_RECHARGE,ServiceType.INTERNET_PACKAGE)

    val genericRecharge = game.serviceType == ServiceType.MOBILE_RECHARGE && product.providerId == null
    val knownNetwork = AfghanPhoneUtils.operatorCode(recipientId)
    var manualCode by rememberSaveable(recipientId) { mutableStateOf(draft?.notes?.substringBefore("\n")?.removePrefix("شبکه: ")) }
    val network = pageState.providers.firstOrNull { it.isActive && (it.id == product.providerId ||
        genericRecharge && it.code.equals(knownNetwork ?: manualCode,true)) }
    val orderNotes = if(genericRecharge && network!=null) {
        "شبکه: " + network.code + "\n" + (if(notes.startsWith("شبکه: ")) notes.substringAfter("\n","") else notes).trim()
    } else notes.trim()

    // Keep the real catalog visible under the purchase sheet, as in the HTML reference.
    GameDetailsScreen(state, game.id, onBack, {}, {})
    ReferencePurchaseSheet("ثبت سفارش", onBack, actions = {
            PrimaryButton(
                text = "ثبت سفارش",
                isLoading = state.actionInProgress,
                enabled = !savingDraft && state.isOnline && state.wallet != null && visiblePrice > 0 && (isRetry || canPlaceNew && hasEnoughBalance),
                onClick = onClick@{
                    if (!isRetry && !canPlaceNew) return@onClick
                    if (genericRecharge && network == null) { validationError="شبکهٔ دریافت‌کننده را انتخاب کنید."; return@onClick }
                    val normalized=com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(recipientId.trim())
                    val cleaned=if(needsPlayerId) normalized else com.example.domain.model.AfghanPhoneUtils.tryNormalizeToE164(normalized).orEmpty()
                    val inferred = AfghanPhoneUtils.operatorCode(cleaned)
                    if (!needsPlayerId && inferred != null && network != null && !network.code.equals(inferred,true) &&
                        !(inferred=="ATOMA" && network.code.equals("MTN",true))) {
                        validationError = "شماره با شبکهٔ بسته مطابقت ندارد."
                    } else if (needsPlayerId && (cleaned.length !in 5..128 || cleaned.any(Char::isISOControl))) {
                        validationError = "شناسه بازیکن (Player ID) معتبر وارد کنید."
                    } else if (!needsPlayerId && cleaned.length < 9) {
                        validationError = "شماره موبایل معتبر وارد کنید."
                    } else if (isRetry && (cleaned != firstRecipient || orderNotes.trim() != firstNotes)) {
                        validationError = "درخواست در حال بررسی است. برای تلاش دوباره، شناسه و توضیحات قبلی را بدون تغییر بفرستید."
                    } else {
                        validationError = null
                        if (!isRetry) {
                            firstQuotePrice = finalPriceMinor
                            firstQuoteCurrency = currency.code
                            firstRecipient = cleaned
                            firstNotes = orderNotes.trim()
                        }
                        onConfirmOrder(cleaned, orderNotes.trim(), idempotencyKey, quoteCurrency, visiblePrice)
                    }
                },
                modifier = Modifier.weight(1f),
                testTag = "checkout_confirm_button"
            )
        Button(enabled = !savingDraft, onClick = {
            savingDraft = true
            checkoutScope.launch {
                try {
                    if(user!=null && com.example.data.remote.JahanApi.pendingPurchase(user.id)?.submitted==false)
                        com.example.data.remote.JahanApi.finishPurchase(user.id,idempotencyKey)
                    onBack()
                } catch(e: CancellationException) { throw e }
                catch(_: Exception) { validationError="ذخیرهٔ پیش‌نویس تأیید نشد؛ دوباره تلاش کنید." }
                finally { savingDraft = false }
            }
        },modifier = Modifier.weight(1f).height(48.dp),shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF2F5F9),contentColor = Color(0xFF43556A))) { Text("انصراف") }
    }) {
        Text("${game.name} — ${product.title}", style = ArianaTypography.Body)
        network?.let { Text(it.persianName, style = ArianaTypography.SectionHeading) }
        if(genericRecharge && knownNetwork==null) Row(Modifier.horizontalScroll(rememberScrollState())) {
            pageState.providers.filter { it.isActive }.forEach { p -> TextButton(onClick={manualCode=p.code}) { Text(p.persianName) } }
        }
        Text(formatCurrencyAmount(visiblePrice, quoteCurrency), style = ArianaTypography.CardTitle.copy(color = ArianaColors.PrimaryBlue))
        AppTextField(recipientId, { recipientId = it; validationError = null },
            if(needsPlayerId) "شناسه بازیکن (Player ID)" else "شماره موبایل دریافت‌کننده",
            if(needsPlayerId) "شماره یا آی‌دی" else "شماره موبایل", keyboardType = KeyboardType.Number, testTag = "checkout_recipient_input")
        var showNotes by remember { mutableStateOf(notes.isNotBlank()) }
        TextButton(onClick = { showNotes = !showNotes }, contentPadding = PaddingValues(0.dp)) { Text("توضیحات و جزئیات سفارش") }
        if(showNotes) {
            AppTextField(notes, { notes = it }, "توضیحات (اختیاری)", singleLine = false)
            Text("موجودی قابل استفاده: ${formatCurrencyAmount(balanceMinor,currency)}", style = ArianaTypography.Secondary)
            if(needsPlayerId) Text("هرگز رمز عبور بازی را وارد نکنید.", style = ArianaTypography.Caption)
        }
        if(!canPlaceNew && !isRetry) Text("فروش این بسته فعلاً غیرفعال است.", color = ArianaColors.Error)
        else if(!hasEnoughBalance && !isRetry) {Text("موجودی حساب شما برای این خرید کافی نیست.", color = ArianaColors.Error); if(onCharge!=null) TextButton(enabled = !savingDraft, onClick={
            savingDraft = true
            checkoutScope.launch {
                try {
                    if(user!=null && state.backendMode==com.example.data.repository.BackendMode.LiveSupabase){
                        val pending=com.example.data.remote.PendingPurchase(productId,customAmountMinor,recipientId,orderNotes.trim(),idempotencyKey,currency.code,finalPriceMinor,false)
                        com.example.data.remote.JahanApi.rememberPurchase(user.id,pending)
                    }
                    onCharge()
                } catch(e: CancellationException) { throw e }
                catch(_: Exception) { validationError="ابتدا نتیجهٔ خرید قبلی را در سفارش‌ها بررسی کنید." }
                finally { savingDraft = false }
            }
        }){Text("شارژ و بازگشت به این خرید")}}
        val displayedErr = validationError ?: state.actionError
        if(!displayedErr.isNullOrBlank()) Text(displayedErr, color = ArianaColors.Error)
    }
}

@Composable
fun OrderConfirmationScreen(
    order: Order?,
    onViewOrder: (String) -> Unit,
    onBackToHome: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(12.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(ArianaColors.SuccessSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "ثبت شد",
                    tint = ArianaColors.Success,
                    modifier = Modifier.size(48.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("سفارش شما ثبت شد", style = ArianaTypography.DisplayHero.copy(fontSize = 24.sp))
            Spacer(Modifier.height(6.dp))
            Text(
                text = "سفارش شما برای انجام به تیم اجرایی ارسال گردید و پس از تکمیل به شما اطلاع داده می‌شود.",
                style = ArianaTypography.Body.copy(color = ArianaColors.TextSecondary),
                textAlign = TextAlign.Center
            )

            if (order != null) {
                Spacer(Modifier.height(22.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = ArianaColors.Surface,
                    border = BorderStroke(1.dp, ArianaColors.Border)
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SummaryLine("شماره سفارش", order.orderNumber)
                        SummaryLine("محصول", order.packageLabel)
                        SummaryLine("گیرنده", order.recipientId)
                        SummaryLine("مبلغ پرداختی", formatCurrencyAmount(order.priceMinor, order.currency))
                        SummaryLine("تاریخ", formatPersianDateTime(order.createdAtEpochMs))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("وضعیت", style = ArianaTypography.Secondary)
                            StatusIndicator(status = order.status)
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            if (order != null) {
                PrimaryButton(
                    text = "مشاهده سفارش",
                    onClick = { onViewOrder(order.id) },
                    testTag = "view_created_order_button"
                )
            }
            SecondaryButton(
                text = "برگشت به خانه",
                onClick = onBackToHome
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = ArianaTypography.Secondary)
        Text(text = value, style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold))
    }
}

@Composable
fun MobileRechargeScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onProceedToCheckout: (productId: String, amountMinor: Long?, phone: String) -> Unit,
    initialPhone:String="", initialProviderId:String?=null
) {
    val providerWindow=rememberCatalogWindow(state,"telecom_providers",mapOf("is_active" to "true"))
    val providers=(providerWindow.rows.mapNotNull{it.provider}+state.providers).distinctBy{it.id}.filter{it.isActive}
    var phoneNumber by rememberSaveable(initialPhone) { mutableStateOf(initialPhone) }
    var manualProvider by rememberSaveable(phoneNumber) { mutableStateOf(initialProviderId.takeIf { phoneNumber == initialPhone }) }
    val detected = AfghanPhoneUtils.operatorCode(phoneNumber)
    val matched = providers.firstOrNull { it.code.equals(detected, true) || detected == "ATOMA" && it.code.equals("MTN", true) }
    val selectedProvider = if(detected != null) matched else providers.firstOrNull { it.id == manualProvider }
    var customAmountText by rememberSaveable { mutableStateOf("") }
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    val productWindow=rememberCatalogWindow(state,"catalog_products",mapOf("visible" to "true","service_type" to "mobile_recharge",
        "provider_or_generic" to selectedProvider?.id.orEmpty()),enabled=selectedProvider!=null)
    val pageState=state.withCatalogRows(productWindow.rows)
    val activeRechargeGames = pageState.games.filter { it.isActive && it.serviceType == ServiceType.MOBILE_RECHARGE }
        .associateBy { it.id }
    val activeProviderIds = (providers+pageState.providers).filter{it.isActive}.map { it.id }.toSet()
    val providerId = selectedProvider?.id
    val rechargeProducts = pageState.products.filter {
        it.gameId in activeRechargeGames && it.isVisibleInCatalog() &&
            (providerId != null && (it.providerId == providerId || it.providerId == null))
    }.sortedBy { it.sortOrder }
    fun canBuyRecharge(product: ProductPackage): Boolean =
        providerId != null && (product.providerId == null || product.providerId == providerId) &&
            product.isAvailableForPurchase(currency, activeRechargeGames[product.gameId], activeProviderIds)
    val normalizedPhone = AfghanPhoneUtils.tryNormalizeToE164(phoneNumber)
    val rechargeConnectionReady = state.isOnline && providerId != null
    val rechargeAvailable = rechargeConnectionReady && normalizedPhone != null

    var providersOpen by remember { mutableStateOf(false) }
    var historyOrder by remember { mutableStateOf<Order?>(null) }
    if(providersOpen) ReferenceDialog("انتخاب شبکه مخابراتی", { providersOpen = false }) {
        BusinessPageControls(providerWindow)
        providers.forEach { provider ->
            TextButton(onClick = { manualProvider = provider.id; providersOpen = false }, modifier = Modifier.fillMaxWidth()) {
                referenceProviderArtwork(provider.code)?.let { res -> androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(res),null,Modifier.size(35.dp)) }
                Spacer(Modifier.width(10.dp)); Text(provider.persianName)
            }
        }
    }
    historyOrder?.let { order -> ReferenceDialog("جزئیات شارژ", { historyOrder = null }) {
        Text(formatCurrencyAmount(order.priceMinor,order.currency));Text(order.recipientId);Text(order.status.persianLabel)
        Text("#${order.orderNumber}");Text(formatPersianDateTime(order.createdAtEpochMs))
    } }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
        AppHeader(title = "شارژ افغانستان", showBack = true, onBack = onBack)
        Spacer(Modifier.height(8.dp))
        if(!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReferencePanel {
                TextButton(onClick = { providersOpen = true }, enabled = detected == null,
                    modifier = Modifier.heightIn(min=48.dp)) {
                    selectedProvider?.let { provider ->
                        referenceProviderArtwork(provider.code)?.let { res ->
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(res),null,Modifier.size(40.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(selectedProvider?.persianName ?: if(detected!=null) "این شبکه در فروشگاه فعال نیست" else "انتخاب شبکه مخابراتی",style = ArianaTypography.SectionHeading)
                }
                AppTextField(phoneNumber,{ phoneNumber = it },"شماره موبایل","07 یا +93",keyboardType = KeyboardType.Phone,testTag="recharge_phone")
                AmountInput(customAmountText,{ customAmountText = it },currency,"مبلغ شارژ")
                Spacer(Modifier.height(12.dp))
                val customMinor = parseCurrencyInputToMinor(customAmountText,currency)
                if(customAmountText.isNotEmpty() && customMinor==null) Text("مبلغ با واحد پول حساب سازگار نیست؛ اعشار فقط برای دالر مجاز است.",color=ArianaColors.Error)
                val baseProduct = rechargeProducts.firstOrNull(::canBuyRecharge)
                PrimaryButton("ارسال به مقصد",enabled = rechargeAvailable && customMinor != null && customMinor > 0 && baseProduct != null,
                    onClick = { if(rechargeConnectionReady && normalizedPhone != null && customMinor != null && customMinor > 0 && baseProduct != null)
                        onProceedToCheckout(baseProduct.id,customMinor,normalizedPhone) })
            }
            val recent = state.userOrders.filter { it.serviceType == ServiceType.MOBILE_RECHARGE }.take(3)
            if(recent.isNotEmpty()) ReferencePanel {
                recent.forEach { order -> Row(Modifier.fillMaxWidth().clickable { historyOrder = order }.padding(vertical = 9.dp),verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.example.R.drawable.ref_charge),null,Modifier.size(35.dp))
                    Spacer(Modifier.width(8.dp)); Column(Modifier.weight(1f)) { Text(formatCurrencyAmount(order.priceMinor,order.currency));Text(order.recipientId,style = ArianaTypography.Caption) }
                    Text("⌄",color = ArianaColors.PrimaryBlue)
                } }
            }
            BusinessPageControls(productWindow)
            if(rechargeProducts.isEmpty()&&!productWindow.loading) EmptyState("شارژ فعلاً در دسترس نیست","برای این شبکه و واحد پول، بستهٔ فعال وجود ندارد.")
            else {
                Text("مبالغ پیشنهادی",style = ArianaTypography.SectionHeading)
                rechargeProducts.forEach { product ->
                    val allowed = canBuyRecharge(product)
                    ProductPackageCard(product,currency,{ if(allowed && rechargeConnectionReady && normalizedPhone != null) onProceedToCheckout(product.id,null,normalizedPhone) },
                        buyEnabled = rechargeAvailable,saleAvailable = allowed)
                }
            }
        }
    }
}

@Composable
fun InternetPackagesScreen(state: ArianaAppUiState, onBack: () -> Unit, onBuyPackage: (ProductPackage) -> Unit,
    onBuyWithRecipient: ((ProductPackage, String) -> Unit)? = null,
    onRecharge: ((String,Long?,String)->Unit)? = null) {
    val providerWindow=rememberCatalogWindow(state,"telecom_providers",mapOf("is_active" to "true"))
    val providerRows=providerWindow.rows.mapNotNull{it.provider}
    var country by rememberSaveable { mutableIntStateOf(-1) }
    var selectedProviderId by rememberSaveable { mutableStateOf("ALL") }
    var duration by rememberSaveable { mutableIntStateOf(0) }
    var phone by rememberSaveable { mutableStateOf("") }
    val names = listOf("افغانستان")
    val flags = listOf(com.example.R.drawable.ref_flag0, com.example.R.drawable.ref_flag1, com.example.R.drawable.ref_flag2,
        com.example.R.drawable.ref_flag3, com.example.R.drawable.ref_flag4, com.example.R.drawable.ref_flag5)
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    val productWindow=rememberCatalogWindow(state,"catalog_products",mapOf("visible" to "true","service_type" to "internet_package",
        "provider_id" to selectedProviderId.takeUnless{it=="ALL"}.orEmpty(),"duration" to duration.takeUnless{it==0}?.toString().orEmpty()),enabled=country==0)
    val pageState=state.withCatalogRows(productWindow.rows)
    val providers=(providerRows+pageState.providers).distinctBy{it.id}.filter{it.isActive}
    val internetGames = pageState.games.filter { it.isActive && it.serviceType == ServiceType.INTERNET_PACKAGE }.associateBy { it.id }
    val activeProviderIds = providers.map { it.id }.toSet()
    val durations = listOf("همه","روزانه","هفتگی","ماهانه","شبانه","نامحدود")
    val packages = pageState.products.filter { product ->
        country == 0 && product.gameId in internetGames && product.isVisibleInCatalog() &&
            (selectedProviderId == "ALL" || product.providerId == selectedProviderId) &&
            (duration == 0 || when(duration) {
                1 -> Regex("روز|daily", RegexOption.IGNORE_CASE).containsMatchIn("${product.validityLabel} ${product.title}")
                2 -> Regex("هفت|weekly", RegexOption.IGNORE_CASE).containsMatchIn("${product.validityLabel} ${product.title}")
                3 -> Regex("ماه|monthly", RegexOption.IGNORE_CASE).containsMatchIn("${product.validityLabel} ${product.title}")
                4 -> Regex("شب|night", RegexOption.IGNORE_CASE).containsMatchIn("${product.validityLabel} ${product.title}")
                else -> "نامحدود" in (product.validityLabel.orEmpty()+product.title)
            })
    }.sortedBy { it.sortOrder }
    var showingProducts by rememberSaveable { mutableStateOf(false) }
    var typeOpen by rememberSaveable { mutableStateOf(false) }
    var rechargeOpen by rememberSaveable { mutableStateOf(false) }
    if(country==0) {
        fun leave() {
            if(typeOpen) typeOpen=false
            else if(rechargeOpen) rechargeOpen=false
            else if(showingProducts) showingProducts=false
            else country=-1
        }
        androidx.activity.compose.BackHandler { leave() }
        if(rechargeOpen && onRecharge!=null) {
            MobileRechargeScreen(state,{leave()},onRecharge,phone,selectedProviderId)
            return
        }
        val order=listOf("ETISALAT","SALAAM","ROSHAN","AWCC","ATOMA")
        ReferenceFrame(Modifier.safeDrawingPadding()) {
            Box(Modifier.fillMaxSize().then(if(typeOpen)Modifier.blur(4.ru) else Modifier)){
                if(showingProducts){
                    val offers=packages.map { product ->
                        val price=product.priceFor(currency)
                        val provider=providers.firstOrNull { it.id==product.providerId }
                        val allowed=state.isOnline && product.isAvailableForPurchase(currency,internetGames[product.gameId],activeProviderIds)
                        val click:(()->Unit)?=if(allowed) ({
                            if(onBuyWithRecipient!=null && phone.isNotBlank())onBuyWithRecipient(product,phone) else onBuyPackage(product)
                        }) else null
                        ReferenceOffer(product.title,provider?.let{referenceProviderArtwork(it.code)},null,
                            if(price>0)formatCurrencyAmount(price,currency).substringBeforeLast(" ") else "—",currency.symbolLabel,click,imageUrl=com.example.data.remote.catalogArtworkUrl(product.imageKey))
                    }
                    Column { BusinessPageControls(productWindow)
                        OffersPage("بسته انترنت افغانستان",durations,duration,{duration=it},offers,{leave()},LocalCustomerHome.current)
                    }
                } else {
                    val choices=providers.sortedBy{order.indexOf(it.code.uppercase()).let{n->if(n<0)99 else n}}.map { provider ->
                        val art=when(provider.code.uppercase()){
                            "ETISALAT" -> com.example.R.drawable.af_operator_0
                            "ROSHAN" -> com.example.R.drawable.af_operator_2
                            "AWCC" -> com.example.R.drawable.af_operator_3
                            else -> referenceProviderArtwork(provider.code)
                        }
                        CarrierOption(provider.persianName.ifBlank{provider.name},art,selectedProviderId==provider.id, {
                            selectedProviderId=if(selectedProviderId==provider.id)"ALL" else provider.id
                        })
                    }
                    Column { BusinessPageControls(providerWindow)
                        OperatorPage(choices,phone,{phone=it},{leave()},LocalCustomerHome.current,{typeOpen=true})
                    }
                }
            }
            if(typeOpen) NativeReferenceModal({typeOpen=false}) {
                TypeDialog({typeOpen=false},onRecharge?.let { {typeOpen=false;rechargeOpen=true} }) { typeOpen=false;showingProducts=true }
            }
        }
        return
    }
    androidx.activity.compose.BackHandler(enabled = country >= 0) { country = -1 }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
        AppHeader(title = if(country < 0) "انتخاب کشور" else "بسته‌های انترنت ${names[country]}", showBack = true,
            onBack = { if(country >= 0) country = -1 else onBack() })
        Spacer(Modifier.height(8.dp))
        if(!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        if(country < 0) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                ReferencePanel {
                    names.indices.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { index ->
                                Surface(Modifier.weight(1f).heightIn(min = 112.dp).clickable { country = index }.testTag("country_$index"),
                                    shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Color(0xFFE3EAF3)), color = Color.White) {
                                    Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(flags[index]), names[index],
                                            Modifier.size(72.dp,48.dp).clip(RoundedCornerShape(6.dp)))
                                        Text(names[index], style = ArianaTypography.BodyMedium)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        } else {
            Box(Modifier.padding(16.dp)){EmptyState("بسته‌ای یافت نشد","برای این انتخاب بسته‌ای در کاتالوگ موجود نیست.")}
        }
    }
}
