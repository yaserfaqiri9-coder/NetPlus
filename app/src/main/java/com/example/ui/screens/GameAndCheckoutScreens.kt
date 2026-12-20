package com.example.ui.screens
import androidx.compose.material.icons.filled.Favorite

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import com.example.R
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
import kotlinx.serialization.json.*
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
    onBuyPackage: (ProductPackage) -> Unit,
    providerFilter:String="", marketRecipient: String = "", changeRecipient: ((String) -> Unit)? = null
) {
    val gameWindow=rememberCatalogWindow(state,"games",mapOf("id" to gameId))
    val game=gameWindow.rows.firstOrNull{it.game?.id==gameId}?.game
    var selectedTab by rememberSaveable(gameId) { mutableIntStateOf(0) }
    if (game == null) {
        Column(modifier = Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
            CustomerHeader("جزئیات خدمت", onBack)
            Column(Modifier.padding(16.dp)) {
                if(gameWindow.loading) LoadingState() else if (gameWindow.error == null) ErrorState(message = "این خدمت در دسترس نیست.")
                if(gameWindow.error!=null)BusinessPageControls(gameWindow)
            }
        }
        return
    }

    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    var search by rememberSaveable(gameId,providerFilter){mutableStateOf("")}
    var duration by rememberSaveable(gameId,providerFilter){mutableIntStateOf(0)}
    val market=game.marketKind.isNotEmpty()
    val packageWindow=rememberCatalogWindow(state,"catalog_products",mapOf("game_id" to gameId,"provider_id" to providerFilter,"visible" to "true",
        "q" to search.trim(),"duration" to if(duration==0)"" else duration.toString(),
        "tab_group" to if(selectedTab==1)"VARIETY" else "PACKAGES"),enabled=selectedTab<2)
    val pageState=state.withCatalogRows(packageWindow.rows)
    val activeProviderIds = pageState.providers.filter { it.isActive && game.acceptsNetwork(it.id) }.map { it.id }.toSet()
    val packages = remember(pageState.products, gameId, game,providerFilter,search) {
        pageState.products.filter { game.isActive && it.gameId == gameId && game.acceptsNetwork(it.providerId) && it.isVisibleInCatalog() &&
            (providerFilter.isBlank() || it.providerId==providerFilter) }
            .sortedBy { it.sortOrder }
    }
    val packageTabLabel = if (game.id == "game_pubg") "بسته‌های UC" else "بسته‌ها"
    val tabs = listOf(packageTabLabel, "متنوع", "راهنمای خرید")

    val displayedPackages = when (selectedTab) {
        0 -> packages.filter { it.tabGroup == "PACKAGES" }
        1 -> packages.filter { it.tabGroup == "VARIETY" }
        else -> emptyList()
    }

    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding()) {
        CustomerHeader(game.name, onBack) {
            val favorite = game.id in state.favoriteGameIds
            IconButton(onClick = onToggleFavorite) {
                Icon(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    if (favorite) "حذف از علاقه‌مندی‌ها" else "افزودن به علاقه‌مندی‌ها", tint = CustomerBlue)
            }
        }
        if(market&&selectedTab<2)Column(Modifier.padding(horizontal=16.dp)){
            if (changeRecipient != null) Entry(marketRecipient, changeRecipient, "شمارهٔ گیرنده " + game.dialPrefix, KeyboardType.Phone, "internet_phone")
            AppTextField(search,{search=it.take(100)},"جستجوی بسته")
            if(game.marketKind!="recharge")StoreFilters(listOf("همه","روزانه","هفتگی","ماهانه","شبانه","نامحدود"),duration){duration=it}
        }
        Box(Modifier.padding(horizontal = 16.dp)) { StoreFilters(tabs, selectedTab) { selectedTab = it } }
        LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 28.dp)) {
            if (!state.isOnline) item { CustomerOffline(state.localPrefs.lastSyncEpochMs) }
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
                            if (game.description.isNotBlank()) Text(game.description, style = ArianaTypography.Secondary)
                            val recipient = "مشخصات گیرنده"
                            Text(
                                text = "بسته را انتخاب کنید. $recipient و مبلغ را بررسی کنید. پس از ثبت، مبلغ از کیف پول کم می‌شود. هرگز رمز عبور نفرستید.",
                                style = ArianaTypography.Body.copy(color = ArianaColors.TextSecondary, lineHeight = 23.sp)
                            )
                        }
                    }
                }
            } else if (displayedPackages.isEmpty() && !packageWindow.loading && packageWindow.error == null) {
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
                        val allowed = (game.marketKind!="recharge" || product.amountLabel.matches(Regex("[1-9][0-9]{0,11} [A-Z]{3}"))) && (game.marketKind.isEmpty() || game.deliveryVerified && product.providerId!=null) && product.isAvailableForPurchase(currency, game, activeProviderIds)
                        ProductPackageCard(
                            product = product,
                            currency = currency,
                            onBuyClick = { if (allowed && state.isOnline) onBuyPackage(product) },
                            buyEnabled = state.isOnline,
                            saleAvailable = allowed,
                            network = pageState.providers.firstOrNull{it.id==product.providerId}
                        )
                    }
                }
            }
            if (selectedTab < 2) item { StorePaging(packageWindow) }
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
    onCharge: (() -> Unit)? = null,
    initialNetwork: String? = null,
    secureConfirm: ((String,String,String,Currency,Long,String,String?)->Unit)? = null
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

    var forOther by rememberSaveable(user?.id, productId) { mutableStateOf(draft?.finalCustomer != null) }
    var otherName by rememberSaveable(user?.id, productId) { mutableStateOf(draft?.finalCustomer.orEmpty()) }
    val finalCustomer = otherName.trim().takeIf { forOther }
    val customerName = finalCustomer ?: user?.fullName.orEmpty()
    var validationError by remember { mutableStateOf<String?>(null) }
    val idempotencyKey = rememberSaveable(productId, customAmountMinor) { draft?.key ?: (if (customAmountMinor != null) "afn3:" else "") + UUID.randomUUID().toString() }
    // A retry after a network interruption must retain the exact approved quote.
    var firstQuotePrice by rememberSaveable(productId, customAmountMinor) { mutableStateOf<Long?>(draft?.takeIf{it.submitted}?.price) }
    var firstQuoteCurrency by rememberSaveable(productId, customAmountMinor) { mutableStateOf<String?>(draft?.takeIf{it.submitted}?.currency) }
    var firstRecipient by rememberSaveable(productId, customAmountMinor) { mutableStateOf<String?>(draft?.recipient) }
    var firstNotes by rememberSaveable(productId, customAmountMinor) { mutableStateOf<String?>(draft?.notes) }

    if (product == null || game == null) {
        Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
            CustomerHeader("تأیید سفارش", onBack)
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
    // Legacy drafts carry a wallet amount. Never reinterpret those on a retry.
    val faceAfn = customAmountMinor?.takeIf { idempotencyKey.startsWith("afn3:") }
    val needsRate = faceAfn != null && firstQuotePrice == null && product.priceAfn>0 && product.priceFor(currency)>0
    var rateAttempt by remember(product.id,currency) { mutableIntStateOf(0) }
    val confirmedRate = if (needsRate) rememberSimRate(state,product,currency,rateAttempt) else null
    if (needsRate && (confirmedRate == null || confirmedRate.base == 0L) && state.isOnline) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            CustomerHeader("بررسی شارژ",onBack)
            Box(Modifier.padding(16.dp)) {
                if (confirmedRate == null) Text("در حال دریافت نرخ فروش…")
                else TextButton(onClick={rateAttempt++}) { Text("دریافت دوبارهٔ نرخ شارژ") }
            }
        }
        return
    }
    val finalPriceMinor = when {
        faceAfn != null -> confirmedRate?.debit(faceAfn) ?: 0L
        customAmountMinor != null -> customAmountMinor
        else -> product.priceFor(currency)
    }
    val visiblePrice = firstQuotePrice ?: finalPriceMinor
    val quoteCurrency = firstQuoteCurrency?.let { Currency.fromCode(it) } ?: currency
    val hasEnoughBalance = balanceMinor >= visiblePrice
    val isRetry = firstQuotePrice != null
    val canPlaceNew = (game.marketKind!="recharge" || customAmountMinor!=null || product.amountLabel.matches(Regex("[1-9][0-9]{0,11} [A-Z]{3}"))) && (game.marketKind.isEmpty() || game.deliveryVerified && product.providerId!=null) && product.isAvailableForPurchase(
        currency, game, pageState.providers.filter { it.isActive && game.acceptsNetwork(it.id) }.map { it.id }.toSet()
    )
    val telecom = game.serviceType in listOf(ServiceType.MOBILE_RECHARGE,ServiceType.INTERNET_PACKAGE) ||
        game.id in setOf("svc_jn_sms", "svc_jn_voice")
    val idRequired = product.requiresPlayerId ?: game.requiresPlayerId
    val needsPlayerId = idRequired && !telecom
    val extraId = telecom && idRequired
    val marker = "شناسه مشتری: "
    val storedNotes = draft?.notes.orEmpty()
    val storedId = storedNotes.substringAfterLast('\n').takeIf { extraId && it.startsWith(marker) }?.removePrefix(marker)
    var customerId by rememberSaveable(user?.id, productId) { mutableStateOf(storedId.orEmpty()) }
    var notes by rememberSaveable(user?.id, productId) {
        mutableStateOf(if (storedId == null) storedNotes else storedNotes.substringBeforeLast('\n', ""))
    }

    val genericRecharge = game.serviceType == ServiceType.MOBILE_RECHARGE && product.providerId == null
    val knownNetwork = AfghanPhoneUtils.operatorCode(recipientId)
    var manualCode by rememberSaveable(recipientId) { mutableStateOf(if(recipientId == (draft?.recipient ?: initialRecipient)) draft?.notes?.substringBefore("\n")?.removePrefix("شبکه: ") ?: initialNetwork else null) }
    val network = pageState.providers.firstOrNull { it.isActive && game.acceptsNetwork(it.id) && (it.id == product.providerId ||
        genericRecharge && (it.code.equals(knownNetwork ?: manualCode,true) || knownNetwork=="ATOMA" && it.code.equals("MTN",true))) }
    val plainNotes = if(genericRecharge && network!=null) {
        "شبکه: " + network.code + "\n" + (if(notes.startsWith("شبکه: ")) notes.substringAfter("\n","") else notes).trim()
    } else notes.trim()

    val orderNotes = if (extraId && customerId.isNotBlank())
        listOf(plainNotes.trim(), marker + customerId.trim()).filter { it.isNotBlank() }.joinToString("\n") else plainNotes
    val checkoutTitle = if (faceAfn != null) "شارژ دلخواه سیم‌کارت" else product.title
    var reviewed by remember(product.id,user?.id) { mutableStateOf<Pair<String,String>?>(null) }
    reviewed?.let { (recipient,memo) ->
        PurchasePin(PurchaseReview(checkoutTitle,
            faceAfn?.let { moneyCode(it, Currency.AFN) } ?: listOfNotNull(product.amountLabel, product.validityLabel)
                .filter { it.isNotBlank() }.distinct().joinToString(" · ").ifBlank { checkoutTitle },
            moneyCode(visiblePrice, quoteCurrency), recipient,customerName,if(forOther) user?.fullName.orEmpty() else "",
                if (extraId) customerId.trim() else ""),
            network=network,dismiss={ reviewed=null; if(draft?.submitted!=true){firstQuotePrice=null;firstQuoteCurrency=null;firstRecipient=null;firstNotes=null} }) { pin ->
            reviewed=null
            secureConfirm?.invoke(recipient,memo,idempotencyKey,quoteCurrency,visiblePrice,pin,finalCustomer)
        }
    }
    // Avoid a second catalog query and a nested, misleadingly clickable storefront.
    Box(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding()) {
        Column(Modifier.padding(16.dp)) {
            Text(game.name, style = ArianaTypography.ScreenTitle)
            Text(checkoutTitle, style = ArianaTypography.BodyMedium)
        }
    }
    ReferencePurchaseSheet(if (isRetry) "پیگیری ثبت سفارش" else "بررسی سفارش",
        { if (!savingDraft && !state.actionInProgress) onBack() }, actions = {
            PrimaryButton(
                text = if (isRetry) "تلاش دوباره" else "ثبت سفارش",
                isLoading = state.actionInProgress,
                enabled = !savingDraft && state.isOnline && state.wallet != null && visiblePrice > 0 && (isRetry || canPlaceNew && hasEnoughBalance),
                onClick = onClick@{
                    if (!isRetry && (!canPlaceNew || visiblePrice <= 0)) return@onClick
                    if (forOther && (customerName.length !in 2..100 || customerName.none { it.isLetter() } ||
                        customerName.any { it.isISOControl() || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069' })) {
                        validationError="نام مشتری نهایی را وارد کنید."; return@onClick
                    }
                    if (extraId && !isRetry && (customerId.trim().length !in 1..128 || customerId.any(Char::isISOControl))) {
                        validationError = "شناسه مشتری را وارد کنید (حداکثر ۱۲۸ نویسه)."; return@onClick
                    }
                    if (orderNotes.length > 2000 || extraId && !isRetry && notes.lines().any { it.trimStart().startsWith(marker) }) {
                        validationError = "توضیحات را کوتاه کنید و شناسه را فقط در فیلد خودش بنویسید."; return@onClick
                    }
                    if (genericRecharge && network == null) { validationError="شبکهٔ دریافت‌کننده را انتخاب کنید."; return@onClick }
                    val normalized=com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(recipientId.trim())
                    val cleaned=if(needsPlayerId) normalized else marketPhone(normalized,game.dialPrefix,game.nationalLength).orEmpty()
                    val inferred = if(game.dialPrefix=="+93") AfghanPhoneUtils.operatorCode(cleaned) else null
                    if (!needsPlayerId && inferred != null && network != null && !network.code.equals(inferred,true) &&
                        !(inferred=="ATOMA" && network.code.equals("MTN",true))) {
                        validationError = "شماره با شبکهٔ بسته مطابقت ندارد."
                    } else if (needsPlayerId && (cleaned.length !in 5..128 || cleaned.any(Char::isISOControl))) {
                        validationError = "شناسهٔ معتبر بازیکن یا مشتری وارد کنید."
                    } else if (!needsPlayerId && cleaned.isEmpty()) {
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
                        if (secureConfirm!=null) reviewed=cleaned to orderNotes.trim() else onConfirmOrder(cleaned, orderNotes.trim(), idempotencyKey, quoteCurrency, visiblePrice)
                    }
                },
                modifier = Modifier.weight(1f),
                testTag = "checkout_confirm_button"
            )
        Button(enabled = !savingDraft && !state.actionInProgress, onClick = {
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
        },modifier = Modifier.weight(.72f).heightIn(min = 48.dp),contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF2F5F9),contentColor = Color(0xFF43556A))) { Text("انصراف") }
    }) {
        Text(checkoutTitle, style = ArianaTypography.SectionHeading, color = CustomerInk)
        Text(game.name, style = ArianaTypography.Secondary)
        if (faceAfn != null) SummaryLine("شارژ سیم‌کارت",formatCurrencyAmount(faceAfn,Currency.AFN))
        if (visiblePrice > 0) SummaryLine(if (faceAfn == null) "مبلغ سفارش" else "کسر از کیف پول", formatCurrencyAmount(visiblePrice, quoteCurrency))
        else Text("نرخ فروش برای این ارز موجود نیست.", color = ArianaColors.Error)
        SummaryLine("موجودی کیف پول", if (state.wallet == null) "دریافت نشد" else formatCurrencyAmount(balanceMinor, currency))
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        if (isRetry) Text("نتیجهٔ درخواست قبلی هنوز مشخص نیست. با همان اطلاعات دوباره بررسی کنید.", style = ArianaTypography.Secondary)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("خرید برای دیگری", Modifier.weight(1f))
            Switch(checked=forOther, enabled=!isRetry, onCheckedChange={ forOther=it; validationError=null })
        }
        if (forOther && !isRetry) AppTextField(otherName,{ otherName=it.take(100); validationError=null },
            "نام مشتری نهایی",testTag="checkout_customer")
        else SummaryLine("نام مشتری",customerName.ifBlank { "ثبت نشده" })
        if (forOther) SummaryLine("ثبت‌کننده",user?.fullName.orEmpty())
        network?.let { Text(it.persianName, style = ArianaTypography.CardTitle) }
        if (genericRecharge && knownNetwork == null) {
            Text("شبکهٔ دریافت‌کننده", style = ArianaTypography.Secondary)
            val choices = pageState.providers.filter { it.isActive && game.acceptsNetwork(it.id) }
            StoreFilters(choices.map { it.persianName }, choices.indexOfFirst { it.code == manualCode }) {
                manualCode = choices[it].code
                validationError = null
            }
        }
        AppTextField(recipientId, { recipientId = it; validationError = null },
            if(needsPlayerId) (if (game.serviceType == ServiceType.GAME_TOPUP) "شناسه بازیکن (Player ID)" else "شناسه مشتری") else "شماره موبایل دریافت‌کننده",
            if(needsPlayerId) "شماره یا آی‌دی" else "شماره موبایل", keyboardType = if (needsPlayerId) KeyboardType.Ascii else KeyboardType.Phone, testTag = "checkout_recipient_input")
        if (extraId) AppTextField(customerId, { customerId = it; validationError = null },
            "شناسه مشتری", testTag = "checkout_customer_id")
        if (needsPlayerId) Text("هرگز رمز عبور بازی را وارد نکنید.", style = ArianaTypography.Caption)
        var showNotes by rememberSaveable { mutableStateOf(notes.isNotBlank()) }
        TextButton(onClick = { showNotes = !showNotes }, contentPadding = PaddingValues(0.dp)) { Text(if (showNotes) "بستن توضیحات" else "افزودن توضیحات (اختیاری)") }
        if(showNotes) {
            AppTextField(notes, { notes = it }, "توضیحات (اختیاری)", singleLine = false)
        }
        if(!canPlaceNew && !isRetry) Text("فروش این بسته فعلاً غیرفعال است.", color = ArianaColors.Error)
        else if(state.wallet == null) Text("برای خرید، ابتدا موجودی کیف پول را دوباره دریافت کنید.", color = ArianaColors.Error)
        else if(!hasEnoughBalance && !isRetry) {Text("موجودی حساب شما برای این خرید کافی نیست.", color = ArianaColors.Error); if(onCharge!=null) TextButton(enabled = state.isOnline && !savingDraft && !state.actionInProgress, onClick={
            savingDraft = true
            checkoutScope.launch {
                try {
                    if(user!=null && state.backendMode==com.example.data.repository.BackendMode.LiveSupabase){
                        val pending=com.example.data.remote.PendingPurchase(productId,customAmountMinor,recipientId,orderNotes.trim(),idempotencyKey,currency.code,finalPriceMinor,false,finalCustomer)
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
            .verticalScroll(rememberScrollState())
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
                text = "وضعیت سفارش را در بخش سفارش‌ها پیگیری کنید.",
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
                        OrderReceipt(order)
                        order.receiptField("customer")?.let { SummaryLine("نام مشتری",it) }
                        order.receiptField("network")?.let { SummaryLine("شبکه",it) }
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
        Text(text = label, style = ArianaTypography.Secondary, modifier = Modifier.weight(.42f))
        Text(text = value, style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(.58f), textAlign = TextAlign.End)
    }
}

private data class SimRate(val base: Long,val quote: Long) {
    fun debit(amount: Long) = convertSaleAmount(amount,base,quote)
}

@Composable
private fun rememberSimRate(state: ArianaAppUiState, product: ProductPackage?, currency: Currency, attempt: Int = 0): SimRate? {
    if (product == null || product.priceAfn <= 0 || product.priceFor(currency) <= 0) return null
    if (currency == Currency.AFN || state.backendMode != com.example.data.repository.BackendMode.LiveSupabase)
        return SimRate(product.priceAfn, product.priceFor(currency))
    if (!state.isOnline) return null
    val owner = (state.authState as? AuthUiState.Authenticated)?.user?.id ?: return null
    var rate by remember(owner,product,currency,attempt) { mutableStateOf<SimRate?>(null) }
    LaunchedEffect(owner,product,currency,attempt) {
        try {
            val result = com.example.data.remote.JahanApi.rpc("afghan_recharge_rate",buildJsonObject {
                put("p_product_id",product.id);put("p_currency",currency.code)
            })
            val data=Json.parseToJsonElement(result.data).jsonObject
            rate=SimRate(data.getValue("base").jsonPrimitive.long,data.getValue("quote").jsonPrimitive.long)
                .also { require(it.base>0 && it.quote>0) }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { rate = SimRate(0,0) }
    }
    return rate
}

@Composable
fun MobileRechargeScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onProceedToCheckout: (productId: String, amountMinor: Long?, phone: String, network: String) -> Unit,
    initialPhone:String="", initialProviderId:String?=null
) {
    val providerWindow=rememberCatalogWindow(state,"telecom_providers",mapOf("is_active" to "true"))
    val providers=(providerWindow.rows.mapNotNull{it.provider}+state.providers).distinctBy{it.id}.filter{it.isActive && it.id.matchesProviderCountry("+93")}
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
    val activeRechargeGames = pageState.games.filter { it.isActive && it.marketKind.isEmpty() && it.serviceType == ServiceType.MOBILE_RECHARGE }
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
                com.example.ui.components.NetworkMark(provider.logoKey,provider.code,provider.persianName,Modifier.size(35.dp))
                Spacer(Modifier.width(10.dp)); Text(provider.persianName)
            }
        }
    }
    historyOrder?.let { order -> ReferenceDialog("جزئیات شارژ", { historyOrder = null }) {
        order.receiptField("customer")?.let { Text("نام مشتری: $it") }
        OrderReceipt(order)
        Text("برداشت از کیف پول: "+formatCurrencyAmount(order.priceMinor,order.currency));Text(order.recipientId);Text(order.status.persianLabel)
        Text("#${order.orderNumber}");Text(formatPersianDateTime(order.createdAtEpochMs))
    } }
    Page("شارژ افغانستان", onBack) {
            if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
            Paper {
                Row(Modifier.fillMaxWidth().padding(bottom = 1.5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selectedProvider != null) {
                        NetworkMark(selectedProvider.logoKey, selectedProvider.code, selectedProvider.persianName,
                            Modifier.size(69.dp, 48.dp).testTag("recharge_network_logo"))
                        Spacer(Modifier.width(10.dp))
                        Text(selectedProvider.persianName.ifBlank { selectedProvider.name }, Modifier.weight(1f)
                            .testTag("recharge_network_name"), style = ArianaTypography.CardTitle)
                    } else if (phoneNumber.isBlank()) {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.ref_flag0),
                            "افغانستان", Modifier.size(69.dp, 39.dp).clip(RoundedCornerShape(9.dp)))
                    }
                    if (detected == null) TextButton(onClick = { providersOpen = true }) {
                        CustomerLabel(if (selectedProvider == null) "انتخاب شبکه مخابراتی" else "تغییر شبکه", color = LinkBlue)
                    } else if (matched == null) CustomerLabel("این شبکه در فروشگاه فعال نیست")
                }
                Entry(phoneNumber, { phoneNumber = it }, "شماره تلفن", KeyboardType.Phone, "recharge_phone")
                if (phoneNumber.isNotBlank() && normalizedPhone == null) CustomerLabel("شماره را با 07 یا +93 کامل کنید.", size = 12)
                Entry(customAmountText, { customAmountText = it.replace('٫', '.') }, "مبلغ", KeyboardType.Number, "amount_input", unit = "AFN")
                val customMinor = parseCurrencyInputToMinor(customAmountText,Currency.AFN)?.takeIf { it > 0 }
                if(customAmountText.isNotEmpty() && customMinor==null) Text("مبلغ شارژ را به افغانی و بدون اعشار وارد کنید.",color=ArianaColors.Error)
                val eligible = rechargeProducts.filter { canBuyRecharge(it) && it.priceAfn > 0 }
                val candidates = eligible.filter { it.providerId == providerId }.ifEmpty { eligible }
                var selectedRate by rememberSaveable(phoneNumber,providerId,currency) { mutableStateOf<String?>(null) }
                val baseProduct = candidates.firstOrNull { it.id == selectedRate } ?: candidates.firstOrNull()
                if (currency != Currency.AFN && candidates.size > 1) {
                    Text("مبنای نرخ شارژ",style=ArianaTypography.Secondary)
                    StoreFilters(candidates.map { it.title }, candidates.indexOf(baseProduct)) { selectedRate = candidates[it].id }
                }
                var attempt by remember(baseProduct,currency) { mutableIntStateOf(0) }
                val loaded = key(phoneNumber,providerId) { rememberSimRate(state,baseProduct,currency,attempt) }
                val rate = loaded?.takeIf { it.base > 0 }
                if (baseProduct != null && rate == null && state.isOnline) {
                    if (loaded == null) Text("در حال دریافت نرخ فروش…")
                    else TextButton(onClick={attempt++}) { Text("دریافت دوبارهٔ نرخ شارژ") }
                }
                val debit = customMinor?.let { rate?.debit(it) }
                if (providerId != null && !productWindow.loading && baseProduct == null)
                    Text("شارژ دلخواه برای این شبکه به " + currency.symbolLabel + " نرخ فعال ندارد.",style=ArianaTypography.Secondary)
                else if (rate != null && currency != Currency.AFN)
                    SummaryLine("نرخ فروش",formatCurrencyAmount(rate.base,Currency.AFN)+" = "+formatCurrencyAmount(rate.quote,currency))
                if (debit == null && customMinor != null && rate != null) Text("این مبلغ قابل تبدیل نیست.",color=ArianaColors.Error)
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    listOf("مبلغ شارژ" to customMinor?.let { moneyCode(it,Currency.AFN) },
                        "کسر از کیف پول" to debit?.let { moneyCode(it,currency) }).forEachIndexed { index, (name, value) ->
                        val color = if (index == 0) Color(0xffaa5b11) else Color(0xff287448)
                        Column(Modifier.weight(1f).testTag(if (index == 0) "recharge_face" else "recharge_debit").border(1.5.dp,Color(0xff2599f1),RoundedCornerShape(12.dp))
                            .padding(horizontal = 2.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(18.dp).background(color.copy(alpha = .13f), RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
                                    Icon(if (index == 0) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                                        null, Modifier.size(12.dp), tint = color)
                                }
                                CustomerLabel(name, size = 11, color = color, align = TextAlign.Center)
                                CustomerLabel(if (index == 0) "AFN" else currency.code, size = 10, color = color)
                            }
                            CustomerLabel(value?.substringBeforeLast(" ") ?: if (customAmountText.isEmpty()) "0.00" else "—",
                                size = 16, bold = true, color = color)
                        }
                    }
                }
                BlueAction("ارسال به مقصد", rechargeAvailable && debit != null && !state.actionInProgress) {
                    if (rechargeConnectionReady && debit != null && normalizedPhone != null && customMinor != null && baseProduct != null)
                        onProceedToCheckout(baseProduct.id, customMinor, normalizedPhone, requireNotNull(selectedProvider).code)
                }
            }
            Spacer(Modifier.height(9.dp))
            if(user!=null) RechargeHistory(state,user.id){historyOrder=it}
            if (providerId != null) StorePaging(productWindow)
            if (providerId != null && rechargeProducts.isEmpty() && !productWindow.loading && productWindow.error == null)
                CustomerEmpty("بسته‌ای یافت نشد","برای این شبکه بستهٔ شارژ موجود نیست.", Icons.Outlined.SimCard)
            else if (rechargeProducts.isNotEmpty()) {
                Text("مبالغ پیشنهادی",style = ArianaTypography.SectionHeading)
                rechargeProducts.forEach { product ->
                    val allowed = canBuyRecharge(product)
                    ProductPackageCard(product,currency,{ if(allowed && rechargeConnectionReady && normalizedPhone != null) onProceedToCheckout(product.id,null,normalizedPhone,requireNotNull(selectedProvider).code) },
                        buyEnabled = rechargeAvailable,saleAvailable = allowed)
                }
            }
    }
}

@Composable
fun InternetPackagesScreen(state: ArianaAppUiState, onBack: () -> Unit, onBuyPackage: (ProductPackage) -> Unit,
    onBuyWithRecipient: ((ProductPackage, String) -> Unit)? = null,
    onRecharge: ((String,Long?,String,String)->Unit)? = null) {
    val providerWindow=rememberCatalogWindow(state,"telecom_providers",mapOf("is_active" to "true"))
    val providerRows=providerWindow.rows.mapNotNull{it.provider}
    var selectedProviderId by rememberSaveable { mutableStateOf("ALL") }
    var duration by rememberSaveable { mutableIntStateOf(0) }
    var phone by rememberSaveable { mutableStateOf("") }
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    var showingProducts by rememberSaveable { mutableStateOf(false) }
    val productWindow=rememberCatalogWindow(state,"catalog_products",mapOf("visible" to "true","service_type" to "internet_package",
        "provider_id" to selectedProviderId.takeUnless{it=="ALL"}.orEmpty(),"duration" to duration.takeUnless{it==0}?.toString().orEmpty()),enabled=showingProducts)
    val pageState=state.withCatalogRows(productWindow.rows)
    val providers=(providerRows+pageState.providers).distinctBy{it.id}.filter{it.isActive && it.id.matchesProviderCountry("+93")}
    val internetGames = pageState.games.filter { it.isActive && it.marketKind.isEmpty() && it.serviceType == ServiceType.INTERNET_PACKAGE }.associateBy { it.id }
    val activeProviderIds = providers.map { it.id }.toSet()
    val durations = listOf("همه","روزانه","هفتگی","ماهانه","شبانه","نامحدود","ساعتی","ترکیبی")
    val terms = listOf("", "روز|daily", "هفت|weekly", "ماه|monthly", "شب|night", "نامحدود|unlimited", "ساعت|hour", "ترکیبی|combo|mixed")
    fun matches(item: ProductPackage, index: Int) = index == 0 ||
        Regex(terms[index], RegexOption.IGNORE_CASE).containsMatchIn(item.validityLabel.orEmpty()+" "+item.title)
    val available = pageState.products.filter { product ->
        product.gameId in internetGames && product.providerId?.matchesProviderCountry("+93") != false && product.isVisibleInCatalog() &&
            (selectedProviderId == "ALL" || product.providerId == selectedProviderId)
    }
    val filterIndices = durations.indices.filter { it == 0 || it == duration || available.any { p -> matches(p,it) } }
    val packages = available.filter { matches(it,duration) }.sortedBy { it.sortOrder }
    var rechargeOpen by rememberSaveable { mutableStateOf(false) }
    fun leave() {
        if (rechargeOpen) rechargeOpen = false
        else if (showingProducts) showingProducts = false
        else onBack()
    }
    androidx.activity.compose.BackHandler(enabled = showingProducts || rechargeOpen) { leave() }
    if (rechargeOpen && onRecharge != null) {
        MobileRechargeScreen(state, ::leave, onRecharge, phone, selectedProviderId)
        return
    }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding()) {
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        if (showingProducts) {
            val offers = packages.map { product ->
                val price = product.priceFor(currency)
                val provider = providers.firstOrNull { it.id == product.providerId }
                val allowed = product.isAvailableForPurchase(currency,internetGames[product.gameId],activeProviderIds)
                val click: (() -> Unit)? = if (allowed && state.isOnline) ({
                    if (onBuyWithRecipient != null && phone.isNotBlank()) onBuyWithRecipient(product, phone)
                    else onBuyPackage(product)
                }) else null
                ReferenceOffer(product.title, provider?.let { referenceProviderArtwork(it.code) }, null,
                    if (price > 0) formatCurrencyAmount(price,currency).substringBeforeLast(" ") else "—",
                    currency.code, click,
                    description = listOfNotNull(product.amountLabel, product.validityLabel, product.description)
                        .filter { it.isNotBlank() && it != product.title }.distinct().joinToString(" · "),
                    imageUrl = com.example.data.remote.catalogArtworkUrl(provider?.logoKey.orEmpty()) ?: com.example.data.remote.catalogArtworkUrl(product.imageKey),
                    unavailable = if (!state.isOnline) "آفلاین" else "فروش غیرفعال")
            }
            val network = providers.find { it.id == selectedProviderId }
            Page("بسته‌های " + (network?.persianName ?: "انترنت"), ::leave) {
                Entry(phone, { next ->
                    phone = next
                    val code = AfghanPhoneUtils.operatorCode(next)
                    if (code != null) {
                        val id = providers.firstOrNull { it.code.equals(code,true) || code=="ATOMA" && it.code.equals("MTN",true) }?.id
                        if (selectedProviderId != id) { duration=0; selectedProviderId=id ?: "UNAVAILABLE" }
                    }
                }, "شماره موبایل", KeyboardType.Phone, "internet_phone")
                if (selectedProviderId=="UNAVAILABLE") CustomerLabel("این شبکه فعال نیست.")
                offers.forEach { PlanCard(it) }
                if (offers.isEmpty() && !productWindow.loading && productWindow.error == null)
                    CustomerLabel("بسته‌ای یافت نشد")
                var filters by rememberSaveable { mutableStateOf(false) }
                if (filterIndices.size > 1) TextButton(onClick = { filters = !filters }) {
                    CustomerLabel("مدت بسته · " + durations[duration], color = LinkBlue)
                }
                if (filters) StoreFilters(filterIndices.map { durations[it] }, filterIndices.indexOf(duration)) { duration = filterIndices[it]; filters = false }
                StorePaging(productWindow)
            }
        } else {
            val choices = providers.map { provider ->
                CarrierOption(provider.persianName.ifBlank { provider.name }, referenceProviderArtwork(provider.code),
                    selectedProviderId == provider.id, { duration=0; selectedProviderId = provider.id; showingProducts = true },
                    logoUrl = com.example.data.remote.catalogArtworkUrl(provider.logoKey))
            }
            OperatorPage(choices, phone, { phone = it }, ::leave, null, null,
                onRecharge?.let { { rechargeOpen = true } }, heading = "بسته‌های اینترنت", direct = true) {
                StorePaging(providerWindow)
                TextButton(onClick = { duration=0; selectedProviderId = "ALL"; showingProducts = true },
                    modifier = Modifier.testTag("internet_show_packages")) { CustomerLabel("همهٔ شبکه‌ها", color = LinkBlue) }
            }
        }
    }
}

@Composable private fun RechargeHistory(state:ArianaAppUiState,user:String,open:(Order)->Unit){
    val params=mapOf("user_id" to user,"service_type" to "mobile_recharge")
    val cached=state.userOrders.filter{it.userId==user&&it.serviceType==ServiceType.MOBILE_RECHARGE}
    val window=rememberBusinessWindow(state,Pair("recharge",params),cached){source,cursor->source.orders(params,cursor)}
    var summary by remember(user){mutableStateOf("")}
    LaunchedEffect(user,state.isOnline,window.rows.firstOrNull()?.updatedAtEpochMs){
        summary=""
        if(state.isOnline&&com.example.data.remote.JahanApi.currentUserOrNull()?.id==user)try{
            val rows=org.json.JSONArray(com.example.data.remote.JahanApi.request(io.ktor.http.HttpMethod.Get,"/api/recharges/summary").data)
            summary=(0 until rows.length()).joinToString("\n"){i->
                val row=rows.getJSONObject(i)
                val face=if(row.isNull("face"))"مبلغ خدمت نامعلوم" else "مجموع شارژ "+row.getString("face")+" "+row.getString("unit")
                row.getString("count")+" شارژ موفق · "+face+" · مجموع برداشت "+formatCurrencyAmount(row.getLong("debit"),Currency.fromCode(row.getString("currency")))
            }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){summary="جمع شارژها دریافت نشد."}
    }
    val rows = window.rows.filter { it.userId == user && it.serviceType == ServiceType.MOBILE_RECHARGE }
    var expanded by rememberSaveable(user) { mutableStateOf<String?>(null) }
    if (rows.isNotEmpty()) Column(Modifier.fillMaxWidth().background(Color(0xffd8ecff),RoundedCornerShape(10.dp)).padding(9.dp)) {
        rows.forEach { order ->
            val info = runCatching { org.json.JSONObject(order.receiptInfo.orEmpty()) }.getOrNull()
            fun field(k: String) = info?.optString(k)?.takeUnless { it == "null" }.orEmpty()
            val openRow = (expanded ?: rows.first().id) == order.id
            val face = order.faceLabel().replace(" افغانی", " AFN")
            Column(Modifier.padding(bottom = 5.dp).fillMaxWidth().background(Color.White,RoundedCornerShape(9.dp)).padding(10.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = if (openRow) 43.dp else 50.dp).clickable { expanded = if (openRow) "" else order.id },
                    verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.Start) {
                    NetworkArt(referenceProviderArtwork(field("code")), com.example.data.remote.catalogArtworkUrl(field("logo")))
                    Column(Modifier.weight(1f)) {
                        CustomerLabel("\u2066$face\u2069")
                        order.receiptField("customer")?.let { CustomerLabel(it) }
                        CustomerLabel(order.recipientId, size = 12, color = Color(0xff6e7d89))
                    }
                    Icon(if (openRow) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        if (openRow) "بستن جزئیات" else "نمایش جزئیات", Modifier.size(24.dp),
                        tint = if (openRow) Color(0xff585578) else Color(0xff128de8))
                }
                if (openRow) {
                    Spacer(Modifier.height(4.dp))
                    InfoLine("وضعیت انتقال", if (order.status == OrderStatus.COMPLETED) "موفقیت" else order.status.persianLabel, true)
                    InfoLine("مبلغ", moneyCode(order.priceMinor,order.currency), true)
                    val date = java.util.Date(order.createdAtEpochMs)
                    InfoLine("تاریخ", java.text.SimpleDateFormat("yyyy/MM/dd",java.util.Locale.US).format(date))
                    InfoLine("زمان", java.text.SimpleDateFormat("HH:mm",java.util.Locale.US).format(date))
                    CustomerLabel("جزئیات رسید", Modifier.clickable { open(order) }, bold = true, color = LinkBlue)
                }
            }
        }
    }
    if (summary.isNotBlank()) CustomerLabel(summary,size = 12)
    StorePaging(window)
}
