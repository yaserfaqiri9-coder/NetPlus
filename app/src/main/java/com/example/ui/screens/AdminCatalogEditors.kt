package com.example.ui.screens

import com.example.ui.components.visibleFormWindow

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.PrimaryButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.ui.components.AppTextField
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography

// Prices are stored as exact integers; entering "0" on a draft is allowed but
// never allows a price to be advertised or an incomplete package to go active.
internal fun adminCatalogPrice(raw: String, currency: Currency): Long? {
    val value = AfghanPhoneUtils.toAsciiDigits(raw).trim().replace('٫', '.').replace('٬', ',')
    val whole = "(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)"
    val valid = Regex(if (currency == Currency.USD) "$whole(?:\\.[0-9]{1,2})?" else whole)
    if (!valid.matches(value)) return null
    val normalized = value.replace(",", "")
    if (currency != Currency.USD) return normalized.toLongOrNull()
    val pieces = normalized.split('.')
    return (pieces[0] + pieces.getOrNull(1).orEmpty().padEnd(2, '0')).toLongOrNull()
}

internal fun adminCatalogPriceText(minor: Long, currency: Currency): String {
    if (currency != Currency.USD) return minor.toString()
    val whole = minor / 100
    val part = minor % 100
    return if (part == 0L) whole.toString() else "$whole.${part.toString().padStart(2, '0')}"
}

private fun adminCatalogSort(raw: String): Int? =
    AfghanPhoneUtils.toAsciiDigits(raw).trim().toIntOrNull()?.takeIf { it >= 0 }

@Composable
internal fun CatalogProductEditor(
    product: ProductPackage,
    games: List<GameService>,
    providers: List<TelecomProvider>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (ProductPackage) -> Unit,
    selectorControls: @Composable () -> Unit = {},
    guided: Boolean = false,
) {
    var step by remember(product) { mutableIntStateOf(0) }
    var title by remember(product) { mutableStateOf(product.title) }
    var subtitle by remember(product) { mutableStateOf(product.subtitle) }
    var amount by remember(product) { mutableStateOf(product.amountLabel) }
    var validity by remember(product) { mutableStateOf(product.validityLabel.orEmpty()) }
    var description by remember(product) { mutableStateOf(product.description) }
    var idRule by remember(product) { mutableStateOf(product.requiresPlayerId) }
    var gameId by remember(product) { mutableStateOf(product.gameId) }
    var providerId by remember(product) { mutableStateOf(product.providerId) }
    var tabGroup by remember(product) { mutableStateOf(product.tabGroup) }
    var afn by remember(product) { mutableStateOf(adminCatalogPriceText(product.priceAfn, Currency.AFN)) }
    var usd by remember(product) { mutableStateOf(adminCatalogPriceText(product.priceUsdMinor, Currency.USD)) }
    var toman by remember(product) { mutableStateOf(adminCatalogPriceText(product.priceToman, Currency.TOMAN)) }
    var order by remember(product) { mutableStateOf(product.sortOrder.toString()) }
    var active by remember(product) { mutableStateOf(product.isActive) }
    var visible by remember(product) { mutableStateOf(product.catalogVisible) }
    var picture by remember(product) { mutableStateOf(product.imageKey) }
    var uploading by remember { mutableStateOf(false) }
    val service = games.firstOrNull { it.id == gameId }
    val legacyPackage = service?.id in setOf("svc_jn_sms", "svc_jn_voice")
    val needsProvider = service?.serviceType == ServiceType.INTERNET_PACKAGE || legacyPackage ||
        service?.marketKind in setOf("sms", "voice")
    val telecom = needsProvider || service?.serviceType == ServiceType.MOBILE_RECHARGE
    val prices = Triple(adminCatalogPrice(afn, Currency.AFN), adminCatalogPrice(usd, Currency.USD), adminCatalogPrice(toman, Currency.TOMAN))
    val rank = adminCatalogSort(order)
    val termsValid = !active ||
        (service?.isActive == true && listOf(prices.first, prices.second, prices.third).any { it != null && it > 0L } &&
            (amount.isNotBlank() || service.serviceType == ServiceType.MOBILE_RECHARGE) &&
            (service.marketKind!="recharge" || amount.matches(Regex("[1-9][0-9]{0,11} [A-Z]{3}"))) &&
            (service.marketKind.isBlank() || providerId!=null) &&
            (!needsProvider || (providerId != null && validity.isNotBlank())) &&
            (!telecom || providerId == null || providers.any { it.id == providerId && it.isActive }))
    val valid = title.isNotBlank() && service != null && rank != null &&
        prices.first != null && prices.second != null && prices.third != null && termsValid &&
        (!telecom || providerId == null || providers.any { it.id == providerId })
    val advance = guided && step < 2
    val ready = when {
        !advance -> valid
        step == 0 -> title.isNotBlank() && service != null && (!telecom || providerId == null || providers.any { it.id == providerId })
        else -> prices.first != null && prices.second != null && prices.third != null
    }
    CatalogEditorShell(
        title = if (product.id.isBlank()) "افزودن بسته" else "ویرایش بسته", enabled = enabled && ready && !uploading,
        onDismiss = onDismiss, step = if (guided) step else null,
        previous = { if (step > 0 && !uploading) step-- },
        saveLabel = if (advance) "ادامه" else if(product.id.isBlank()) "ثبت بسته" else "ذخیره تغییرات",

        onSave = {
            if (advance) step++ else if (valid) onSave(product.copy(
                title = title.trim(), subtitle = subtitle.trim(), amountLabel = amount.trim(),
                validityLabel = validity.trim().ifBlank { null }, description = description.trim(),
                gameId = gameId, requiresPlayerId = idRule, providerId = providerId.takeIf { telecom },
                tabGroup = tabGroup, priceAfn = checkNotNull(prices.first),
                priceUsdMinor = checkNotNull(prices.second), priceToman = checkNotNull(prices.third),
                sortOrder = checkNotNull(rank), isActive = active, catalogVisible = visible, imageKey = picture
            ))
        },
    ) {
        if (guided) {
            LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth(), color = PanelBlue)
            Text(listOf("مشخصات بسته", "قیمت‌ها", "نمایش و فروش")[step], style = ArianaTypography.SectionHeading)
        }
        if (!guided || step == 0) {
            selectorControls()
            AppTextField(title, { title = it }, label = "نام بسته", testTag = "catalog_product_title")
            CatalogChoice("خدمت", games.map { it.id to it.name }, gameId, enabled, "catalog_product_service") {
                if (it != gameId) {
                    gameId = it
                    providerId = null
                    active = false
                }
            }
            if (telecom) {
                CatalogChoice("اپراتور", listOf("" to (if (needsProvider) "انتخاب شبکه" else "بدون اپراتور مشخص")) +
                    providers.map { it.id to (it.persianName.ifBlank { it.name } + if (it.isActive) "" else " (غیرفعال)") },
                    providerId.orEmpty(), enabled, "catalog_product_provider") { providerId = it.ifBlank { null } }
                if (providers.isEmpty()) Text("فهرست اپراتورها خالی است. از بخش اپراتورها شبکه را اضافه کنید.")
            }
            CatalogChoice("شناسهٔ بازیکن یا مشتری", listOf(
                "inherit" to if (service?.requiresPlayerId == true) "مانند خدمت (لازم)" else "مانند خدمت (لازم نیست)",
                "true" to "لازم است", "false" to "لازم نیست"),
                idRule?.toString() ?: "inherit", enabled, "catalog_product_id_rule") { idRule = it.toBooleanStrictOrNull() }
            if (telecom && (idRule ?: service?.requiresPlayerId ?: false))
                Text("شناسه علاوه بر شمارهٔ موبایل دریافت می‌شود.", style = ArianaTypography.Caption)
            if(games.any{it.id==gameId&&it.marketKind=="recharge"})Text("مبلغ واقعی شارژ را با ارقام لاتین، یک فاصله و کد سه‌حرفی ارز به حروف بزرگ بنویسید.")
            AppTextField(amount, { amount = it }, label = "مقدار یا حجم بسته", testTag = "catalog_product_amount")
            AppTextField(validity, { validity = it }, label = "مدت اعتبار", testTag = "catalog_product_validity")
            CatalogExtras("زیرعنوان، توضیحات و بخش نمایش", keepOpen = false) {
                AppTextField(subtitle, { subtitle = it }, label = "زیرعنوان")
                AppTextField(description, { description = it }, label = "توضیحات")
                CatalogChoice("بخش نمایش", listOf("PACKAGES" to "بسته‌ها", "VARIETY" to "گزینه‌های دیگر"),
                    tabGroup, enabled, "catalog_product_group") { tabGroup = it }
            }
        }
        if (!guided || step == 1) {
            AppTextField(afn, { afn = it }, label = "قیمت افغانی (AFN)", keyboardType = KeyboardType.Number, testTag = "catalog_price_afn")
            AppTextField(usd, { usd = it }, label = "قیمت دالر (USD)", keyboardType = KeyboardType.Decimal, testTag = "catalog_price_usd")
            AppTextField(toman, { toman = it }, label = "قیمت تومان (TOMAN)", keyboardType = KeyboardType.Number, testTag = "catalog_price_toman")
            Text("قیمت دستی بر نرخ تبدیل تأییدشده اولویت دارد.",style=ArianaTypography.Secondary)
            if (guided && product.id.isNotBlank() && enabled) DocumentedCost(product = product.id)
            if (prices.first == null || prices.second == null || prices.third == null) Text("قیمت افغانی و تومان باید عدد صحیح باشد. دالر تا دو رقم اعشار پذیرفته می‌شود.", style = ArianaTypography.Secondary, color = ArianaColors.Error)
        }
        if (!guided || step == 2) {
            CatalogToggle("نمایش به مشتری", visible, enabled, "catalog_product_visible") { visible = it }
            CatalogToggle("فروش فعال", active, enabled, "catalog_product_active") { active = it }
            CatalogExtras("تصویر و ترتیب نمایش", keepOpen = uploading || rank == null) {
                AppTextField(order, { order = it }, label = "ترتیب نمایش", keyboardType = KeyboardType.Number)
                CatalogChoice("تصویر بسته", catalogProductImageChoices(product.id, picture), picture, enabled, "catalog_product_image") { picture = it }
                CatalogMediaPicker(enabled, { uploading = it }) { picture = it }
            }
            if (active && !visible) Text("فروش فقط برای بستهٔ قابل نمایش و ارز دارای قیمت مثبت باز می‌شود.",
                style = ArianaTypography.Secondary)
            if (active && !termsValid) {
                Text("پیش از فعال‌سازی، خدمت و اپراتور مربوط را فعال کنید و قیمت‌های واقعی و مشخصات لازم را وارد کنید.", style = ArianaTypography.Secondary, color = ArianaColors.Error)
            }
        }
    }
}

@Composable
internal fun CatalogServiceEditor(
    service: GameService, categories: List<ServiceCategory>, enabled: Boolean,
    onDismiss: () -> Unit, onSave: (GameService) -> Unit,
    selectorControls: @Composable () -> Unit = {},
) {
    var name by remember(service) { mutableStateOf(service.name) }
    var subtitle by remember(service) { mutableStateOf(service.subtitle) }
    var description by remember(service) { mutableStateOf(service.description) }
    var badge by remember(service) { mutableStateOf(service.badgeText) }
    var picture by remember(service) { mutableStateOf(service.imageKey) }
    var uploading by remember { mutableStateOf(false) }
    var categoryId by remember(service) { mutableStateOf(service.categoryId) }
    var rank by remember(service){mutableStateOf(service.homeOrder.toString())}
    var market by remember(service){mutableStateOf(service.marketKind)}
    var country by remember(service){mutableStateOf(service.countryName)}
    var prefix by remember(service){mutableStateOf(service.dialPrefix)}
    var digits by remember(service){mutableStateOf(service.nationalLength.toString())}
    var verified by remember(service){mutableStateOf(service.deliveryVerified)}
    var featured by remember(service) { mutableStateOf(service.isPopular) }
    var active by remember(service) { mutableStateOf(service.isActive) }
    var type by remember(service) { mutableStateOf(service.serviceType) }
    var requiresId by remember(service) { mutableStateOf(service.requiresPlayerId) }
    val categoryChoices = categories.filter { it.id == service.categoryId || it.isActive && it.type == type.catalogCategory() }
    val selectedCategory = categoryChoices.firstOrNull { it.id == categoryId }
    CatalogEditorShell(if (service.id.isBlank()) "افزودن خدمت" else "ویرایش خدمت",
        enabled && !uploading && adminCatalogSort(rank)!=null &&
            (market.isEmpty() || (country.trim().length in 2..60 && prefix.matches(Regex("[+][1-9][0-9]{0,2}")) &&
                (digits.toIntOrNull()?:0) in 5..(16-prefix.length) && (prefix!="+93"||digits=="9"))) && name.isNotBlank() && selectedCategory != null && (!active || selectedCategory.isActive), onDismiss, {
        onSave(service.copy(
            name = name.trim(), subtitle = subtitle.trim(), description = description.trim(),
            badgeText = badge.trim(), imageKey = picture, categoryId = categoryId, isPopular = featured, isActive = active,
            serviceType = type, requiresPlayerId = requiresId,
            homeOrder=checkNotNull(adminCatalogSort(rank)),marketKind=market,countryName=country.trim(),
            dialPrefix=prefix,nationalLength=digits.toIntOrNull()?:9,deliveryVerified=verified,
        ))
    }) {
        selectorControls()
        AppTextField(name, { name = it }, label = "نام خدمت", testTag = "catalog_service_name")
        if (service.id.isBlank()) {
            CatalogChoice("نوع خدمت", ServiceType.entries.map { it.name to it.persianLabel }, type.name,
                enabled, "catalog_service_kind") { selected ->
                val next = ServiceType.valueOf(selected)
                if (type != next) {
                        market="";verified=false
                    type = next
                    categoryId = ""
                    active = false
                    requiresId = next == ServiceType.GAME_TOPUP
                }
            }
        }
        CatalogToggle("دریافت شناسهٔ بازیکن یا مشتری", requiresId, enabled, "catalog_service_id_rule") { requiresId = it }
        if (requiresId && (type == ServiceType.MOBILE_RECHARGE || type == ServiceType.INTERNET_PACKAGE ||
            service.id in setOf("svc_jn_sms", "svc_jn_voice")))
            Text("شمارهٔ موبایل هم لازم است.", style = ArianaTypography.Caption)
        CatalogChoice("دسته‌بندی", categoryChoices.map { it.id to it.title },
            categoryId, enabled, "catalog_service_category") { categoryId = it }
        CatalogChoice("تصویر موجود", catalogImageChoices(picture), picture,
            enabled, "catalog_service_image") { picture = it }
        if(type==ServiceType.MOBILE_RECHARGE||type==ServiceType.INTERNET_PACKAGE){
            val modes=if(type==ServiceType.MOBILE_RECHARGE)listOf("recharge" to "شارژ موبایل")
                else listOf("internet" to "اینترنت","voice" to "مکالمه","sms" to "پیامک")
            CatalogChoice("نوع بسته یا شارژ",listOf("" to "خدمت داخلی افغانستان")+modes,market,enabled,"market_kind"){market=it;verified=false}
            if(market.isNotEmpty()){
                AppTextField(country,{country=it;verified=false},"نام کشور")
                AppTextField(prefix,{prefix=it;verified=false},"پیش‌شماره با +")
                AppTextField(digits,{digits=it;verified=false},"تعداد ارقام پس از پیش‌شماره",keyboardType=KeyboardType.Number)
                CatalogToggle("مسیر تحویل این خدمت بررسی شده است",verified,enabled){verified=it}
            }
        }
        CatalogToggle("نمایش در صفحه اصلی مشتری", featured, enabled) { featured = it }
        CatalogToggle("فعال در فروشگاه", active, enabled, "catalog_service_active") { active = it }
        CatalogExtras("متن کارت، آپلود تصویر و ترتیب نمایش", keepOpen = uploading || adminCatalogSort(rank) == null) {
            AppTextField(subtitle, { subtitle = it }, label = "زیرعنوان")
            AppTextField(description, { description = it }, label = "توضیحات خدمت")
            AppTextField(badge, { badge = it }, label = "نشان روی کارت")
            CatalogMediaPicker(enabled, { uploading = it }) { picture = it }
            AppTextField(rank,{rank=it},"ترتیب در صفحه اصلی و کشورها",keyboardType=KeyboardType.Number)
        }
        if (service.isActive && !active) Text("با غیرفعال‌کردن خدمت، بسته‌ها و بنرهای وابسته کنار گذاشته می‌شوند.", style = ArianaTypography.Caption)
        if (service.id.isNotBlank()) Text("نوع خدمت پس از ثبت ثابت است.", style = ArianaTypography.Secondary)
    }
}

@Composable
internal fun CatalogProviderEditor(
    provider: TelecomProvider, enabled: Boolean, onDismiss: () -> Unit, onSave: (TelecomProvider) -> Unit,
) {
    var name by remember(provider) { mutableStateOf(provider.name) }
    var logo by remember(provider){mutableStateOf(provider.logoKey)}
    var uploading by remember{mutableStateOf(false)}
    var persian by remember(provider) { mutableStateOf(provider.persianName) }
    var active by remember(provider) { mutableStateOf(provider.isActive) }
    var code by remember(provider) { mutableStateOf(provider.code) }
    var colour by remember(provider) { mutableStateOf(provider.brandColorHex.toString(16).takeLast(6).padStart(6, '0')) }
    val codeKey = code.trim().uppercase(java.util.Locale.ROOT).takeIf { it.matches(Regex("[A-Z0-9_]{2,24}")) }
    val colourValue = colour.trim().removePrefix("#").takeIf { it.matches(Regex("[A-Fa-f0-9]{6}")) }?.toLongOrNull(16)?.or(0xFF000000L)
    CatalogEditorShell(if (provider.id.isBlank()) "افزودن اپراتور" else "ویرایش اپراتور",
        enabled && !uploading && name.isNotBlank() && persian.isNotBlank() && (provider.id.isNotBlank() || codeKey != null) && colourValue != null, onDismiss, {
        onSave(provider.copy(logoKey=logo,name = name.trim(), persianName = persian.trim(), isActive = active,
            code = if (provider.id.isBlank()) checkNotNull(codeKey) else provider.code, brandColorHex = checkNotNull(colourValue)))
    }) {
        AppTextField(persian, { persian = it }, label = "نام نمایشی اپراتور", testTag = "catalog_provider_name")
        AppTextField(name, { name = it }, label = "نام انگلیسی", testTag = "catalog_provider_english")
        if (provider.id.isBlank()) AppTextField(code, { code = it }, label = "کد یکتای اپراتور", placeholder = "ABC", testTag = "catalog_provider_code")
        else Text("کد اتصال: ${provider.code}", style = ArianaTypography.Secondary)
        CatalogToggle("فعال در فروشگاه", active, enabled, "catalog_service_active") { active = it }
        CatalogExtras("لوگو و رنگ کارت", keepOpen = uploading || colourValue == null) {
            Text("لوگوی شبکه")
            CatalogMediaPicker(enabled,{uploading=it}){logo=it}
            if(logo.isNotEmpty())TextButton(onClick={logo=""}){Text("برگشت به لوگوی پیش‌فرض")}
            Text("رنگ کارت", style = ArianaTypography.BodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("1769CD", "00875A", "E30613", "E85D04", "7047BE").forEach { hex ->
                    IconButton(onClick = { colour = hex }, enabled = enabled, modifier = Modifier.weight(1f)) {
                        Box(Modifier.size(32.dp).background(Color(hex.toLong(16) or 0xFF000000L), CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (colour.removePrefix("#").equals(hex, true)) Text("✓", color = Color.White)
                        }
                    }
                }
            }
            AppTextField(colour, { colour = it }, label = "رنگ کارت (کد ۶ رقمی)", placeholder = "1769CD")
        }
        if (provider.isActive && !active) Text("با غیرفعال‌کردن اپراتور، بسته‌های وابسته کنار گذاشته می‌شوند.", style = ArianaTypography.Caption)
    }
}

@Composable
internal fun CatalogCategoryEditor(
    category: ServiceCategory, enabled: Boolean, onDismiss: () -> Unit, onSave: (ServiceCategory) -> Unit,
) {
    var title by remember(category) { mutableStateOf(category.title) }
    var order by remember(category) { mutableStateOf(category.sortOrder.toString()) }
    var active by remember(category) { mutableStateOf(category.isActive) }
    val position = adminCatalogSort(order)
    var type by remember(category) { mutableStateOf(category.type) }
    CatalogEditorShell(if (category.id.isBlank()) "افزودن دسته‌بندی" else "ویرایش دسته‌بندی",
        enabled && title.isNotBlank() && position != null, onDismiss, {
        onSave(category.copy(title = title.trim(), sortOrder = checkNotNull(position), isActive = active, type = type,
            slug = category.slug.ifBlank { "category_" + java.util.UUID.randomUUID().toString().replace("-", "") }))
    }) {
        AppTextField(title, { title = it }, label = "نام دسته‌بندی", testTag = "catalog_category_title")
        if (category.id.isBlank()) CatalogChoice(
            "نوع دسته‌بندی", listOf("GAMES" to "بازی‌ها", "INTERNET" to "اینترنت",
                "RECHARGE" to "شارژ موبایل", "OTHER" to "خدمات دیجیتال"),
            type.name, enabled, "catalog_category_type"
        ) { type = CategoryType.valueOf(it) }
        AppTextField(order, { order = it }, label = "ترتیب نمایش", keyboardType = KeyboardType.Number)
        CatalogToggle("فعال در فروشگاه", active, enabled, "catalog_service_active") { active = it }
        if (category.isActive && !active) Text("با غیرفعال‌کردن دسته، خدمات و بسته‌های وابسته کنار گذاشته می‌شوند.", style = ArianaTypography.Caption)
    }
}

@Composable
internal fun CatalogBannerEditor(
    banner: Banner, games: List<GameService>, enabled: Boolean, onDismiss: () -> Unit, onSave: (Banner) -> Unit,
    selectorControls: @Composable () -> Unit = {},
) {
    var title by remember(banner) { mutableStateOf(banner.title) }
    var subtitle by remember(banner) { mutableStateOf(banner.subtitle) }
    var badge by remember(banner) { mutableStateOf(banner.badge) }
    var picture by remember(banner) { mutableStateOf(banner.imageKey) }
    var uploading by remember { mutableStateOf(false) }
    var target by remember(banner) { mutableStateOf(banner.targetGameId) }
    var order by remember(banner) { mutableStateOf(banner.sortOrder.toString()) }
    var active by remember(banner) { mutableStateOf(banner.isActive) }
    val position = adminCatalogSort(order)
    val valid = title.isNotBlank() && position != null &&
        (!active || (games.any { it.id == target && it.isActive } && picture.isNotBlank()))
    CatalogEditorShell(if (banner.id.isBlank()) "افزودن بنر" else "ویرایش بنر صفحه اصلی", enabled && valid && !uploading, onDismiss, {
        onSave(banner.copy(title = title.trim(), subtitle = subtitle.trim(), badge = badge.trim(), imageKey = picture,
            targetGameId = target, sortOrder = checkNotNull(position), isActive = active))
    }) {
        selectorControls()
        Text("تصویر افقی با نسبت ۲ به ۱ انتخاب کنید.", style = ArianaTypography.Secondary)
        AppTextField(title, { title = it }, label = "عنوان بنر", testTag = "catalog_banner_title")
        CatalogChoice("تصویر موجود", catalogImageChoices(picture), picture,
            enabled, "catalog_banner_image") { picture = it }
        CatalogMediaPicker(enabled, { uploading = it }) { picture = it }
        CatalogChoice("خدمت مقصد", games.map { it.id to it.name }, target, enabled, "catalog_banner_target") { target = it }
        AppTextField(order, { order = it }, label = "ترتیب نمایش", keyboardType = KeyboardType.Number)
        CatalogToggle("فعال در صفحه اصلی", active, enabled) { active = it }
        CatalogExtras("زیرعنوان و نشان بنر", keepOpen = false) {
            AppTextField(subtitle, { subtitle = it }, label = "زیرعنوان")
            AppTextField(badge, { badge = it }, label = "نشان روی بنر")
        }
        if (title.isNotBlank() || picture.isNotBlank()) CatalogExtras("پیش‌نمایش بنر") {
            HomePromotions(listOf(banner.copy(title = title, subtitle = subtitle, imageKey = picture, badge = badge)), emptyList()) {}
        }
        if (active && !valid) {
            Text("برای انتشار بنر، عنوان، تصویر و یک خدمت فعال را انتخاب کنید.", style = ArianaTypography.Secondary, color = ArianaColors.Error)
        }
    }
}

internal fun catalogProductImageChoices(productId: String, current: String): List<Pair<String, String>> {
    val choices = buildList {
        add("" to "خودکار")
        if (productId.isNotBlank()) add("np_$productId" to "طرح اختصاصی این بسته")
        add("np_pubg" to "پابجی موبایل")
        add("np_freefire" to "فری فایر")
        add("np_cod" to "کالاف دیوتی")
        add("np_internet" to "بستهٔ اینترنت")
        add("np_recharge" to "شارژ موبایل")
        add("np_digital" to "خدمات دیجیتال")
    }.distinctBy { it.first }
    return if (choices.any { it.first == current }) choices else listOf(current to "تصویر فعلی بسته") + choices
}

private fun catalogImageChoices(current: String): List<Pair<String, String>> {
    val known = listOf("" to "بدون تصویر", "pubg" to "پابجی موبایل", "freefire" to "فری فایر", "cod" to "کالاف دیوتی")
    return if (known.any { it.first == current }) known else listOf(current to "طرح فعلی خدمت") + known
}

@Composable
private fun CatalogExtras(
    label: String, keepOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val shown = expanded || keepOpen
    TextButton(
        onClick = { expanded = !shown }, enabled = !keepOpen,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(label, Modifier.weight(1f), color = PanelBlue)
        Text(if (shown) "−" else "+", color = PanelBlue, style = ArianaTypography.SectionHeading)
    }
    if (shown) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun CatalogEditorShell(
    title: String, enabled: Boolean, onDismiss: () -> Unit, onSave: () -> Unit,
    step: Int? = null, previous: () -> Unit = {}, saveLabel: String = "ذخیره تغییرات",
    content: @Composable ColumnScope.() -> Unit,
) {
    val back = if (step != null && step > 0) previous else onDismiss
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)) {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        BoxWithConstraints(Modifier.fillMaxSize().background(ArianaColors.Background).visibleFormWindow()) {
          val compact = maxHeight < 320.dp
          Column(Modifier.fillMaxSize()) {

            key(step) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    AdminPanelHeader(title, back)
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                }
            }
            Row(Modifier.fillMaxWidth().background(Color.White).padding(start = 12.dp, end = 12.dp, top = if(compact) 4.dp else 10.dp, bottom = if(compact) 10.dp else 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(text = saveLabel, onClick = { focus.clearFocus(force = true); onSave() }, enabled = enabled,
                    modifier = Modifier.weight(1f), testTag = "catalog_editor_save")
                TextButton(onClick = onDismiss) { Text("انصراف") }
            }
            }
        }
    }
}

@Composable
internal fun CatalogChoice(
    label: String, options: List<Pair<String, String>>, selected: String,
    enabled: Boolean, tag: String, onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selection = options.firstOrNull { it.first == selected }?.second ?: "انتخاب نشده"
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = ArianaTypography.Secondary)
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true }, enabled = enabled && options.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag), shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = PanelInk),
                border = androidx.compose.foundation.BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Text(selection, Modifier.weight(1f))
                Text("⌄", color = ArianaColors.TextSecondary)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (key, option) ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = { expanded = false; onSelect(key) },
                        modifier = Modifier.testTag("${tag}_option_$key")
                    )
                }
            }
        }
    }
}

@Composable
internal fun CatalogToggle(
    title: String, checked: Boolean, enabled: Boolean, tag: String = "",
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = ArianaTypography.BodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.testTag(tag))
    }
}

@Composable
internal fun CatalogArchiveButton(enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) { Text("بایگانی") }
}

internal fun ServiceType.catalogCategory(): CategoryType = when (this) {
    ServiceType.GAME_TOPUP -> CategoryType.GAMES
    ServiceType.INTERNET_PACKAGE -> CategoryType.INTERNET
    ServiceType.MOBILE_RECHARGE -> CategoryType.RECHARGE
    ServiceType.DIGITAL_SERVICE -> CategoryType.OTHER
}
