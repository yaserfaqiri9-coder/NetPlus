package com.example.ui.screens

import androidx.compose.foundation.layout.*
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

private fun adminCatalogPriceText(minor: Long, currency: Currency): String {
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
) {
    var title by remember(product) { mutableStateOf(product.title) }
    var subtitle by remember(product) { mutableStateOf(product.subtitle) }
    var amount by remember(product) { mutableStateOf(product.amountLabel) }
    var validity by remember(product) { mutableStateOf(product.validityLabel.orEmpty()) }
    var description by remember(product) { mutableStateOf(product.description) }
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
    val needsProvider = service?.serviceType == ServiceType.INTERNET_PACKAGE
    val telecom = needsProvider || service?.serviceType == ServiceType.MOBILE_RECHARGE
    val prices = Triple(adminCatalogPrice(afn, Currency.AFN), adminCatalogPrice(usd, Currency.USD), adminCatalogPrice(toman, Currency.TOMAN))
    val rank = adminCatalogSort(order)
    val termsValid = !active ||
        (service?.isActive == true && listOf(prices.first, prices.second, prices.third).any { it != null && it > 0L } &&
            (amount.isNotBlank() || service.serviceType == ServiceType.MOBILE_RECHARGE) &&
            (!needsProvider || (providerId != null && validity.isNotBlank())) &&
            (!telecom || providerId == null || providers.any { it.id == providerId && it.isActive }))
    val valid = title.isNotBlank() && service != null && rank != null &&
        prices.first != null && prices.second != null && prices.third != null && termsValid &&
        (!telecom || providerId == null || providers.any { it.id == providerId })
    CatalogEditorShell(
        title = if (product.id.isBlank()) "افزودن بسته و قیمت‌ها" else "ویرایش بسته و قیمت‌ها", enabled = enabled && valid && !uploading, onDismiss = onDismiss,
        onSave = {
            if (valid) onSave(product.copy(
                title = title.trim(), subtitle = subtitle.trim(), amountLabel = amount.trim(),
                validityLabel = validity.trim().ifBlank { null }, description = description.trim(),
                gameId = gameId, providerId = providerId.takeIf { telecom },
                tabGroup = tabGroup, priceAfn = checkNotNull(prices.first),
                priceUsdMinor = checkNotNull(prices.second), priceToman = checkNotNull(prices.third),
                sortOrder = checkNotNull(rank), isActive = active, catalogVisible = visible, imageKey = picture
            ))
        },
    ) {
        selectorControls()
        AppTextField(title, { title = it }, label = "نام بسته", testTag = "catalog_product_title")
        CatalogChoice("خدمت", games.map { it.id to it.name }, gameId, enabled, "catalog_product_service") {
            if (it != gameId) {
                val previous = service?.serviceType
                gameId = it
                if (previous != games.firstOrNull { game -> game.id == it }?.serviceType) {
                    providerId = null
                    active = false
                }
            }
        }
        if (telecom) {
            CatalogChoice("اپراتور", listOf("" to "بدون اپراتور مشخص") + providers.map { it.id to it.persianName },
                providerId.orEmpty(), enabled, "catalog_product_provider") { providerId = it.ifBlank { null } }
        }
        AppTextField(subtitle, { subtitle = it }, label = "زیرعنوان")
        AppTextField(amount, { amount = it }, label = "مقدار یا حجم بسته", testTag = "catalog_product_amount")
        AppTextField(validity, { validity = it }, label = "مدت اعتبار", testTag = "catalog_product_validity")
        AppTextField(description, { description = it }, label = "توضیحات")
        CatalogChoice("بخش نمایش", listOf("PACKAGES" to "بسته‌ها", "VARIETY" to "گزینه‌های دیگر"),
            tabGroup, enabled, "catalog_product_group") { tabGroup = it }
        AppTextField(afn, { afn = it }, label = "قیمت افغانی (AFN)", keyboardType = KeyboardType.Number, testTag = "catalog_price_afn")
        AppTextField(usd, { usd = it }, label = "قیمت دالر (USD)", keyboardType = KeyboardType.Decimal, testTag = "catalog_price_usd")
        AppTextField(toman, { toman = it }, label = "قیمت تومان (TOMAN)", keyboardType = KeyboardType.Number, testTag = "catalog_price_toman")
        AppTextField(order, { order = it }, label = "ترتیب نمایش", keyboardType = KeyboardType.Number)
        CatalogChoice("تصویر بسته", catalogProductImageChoices(product.id, picture), picture, enabled, "catalog_product_image") { picture = it }
        CatalogMediaPicker(enabled, { uploading = it }) { picture = it }
        CatalogToggle("نمایش به مشتری", visible, enabled, "catalog_product_visible") { visible = it }
        CatalogToggle("فروش فعال", active, enabled, "catalog_product_active") { active = it }
        Text("فروش فقط برای بستهٔ قابل نمایش و ارز دارای قیمت مثبت باز می‌شود.",
            style = ArianaTypography.Secondary)
        if (active && !termsValid) {
            Text("پیش از فعال‌سازی، خدمت و اپراتور مربوط را فعال کنید و قیمت‌های واقعی و مشخصات لازم را وارد کنید.", style = ArianaTypography.Secondary, color = ArianaColors.Error)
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
    var featured by remember(service) { mutableStateOf(service.isPopular) }
    var active by remember(service) { mutableStateOf(service.isActive) }
    var type by remember(service) { mutableStateOf(service.serviceType) }
    var requiresId by remember(service) { mutableStateOf(service.requiresPlayerId) }
    val categoryChoices = categories.filter { it.type == type.catalogCategory() && (it.isActive || it.id == service.categoryId) }
    val selectedCategory = categoryChoices.firstOrNull { it.id == categoryId }
    CatalogEditorShell(if (service.id.isBlank()) "افزودن خدمت" else "ویرایش خدمت",
        enabled && !uploading && name.isNotBlank() && selectedCategory != null && (!active || selectedCategory.isActive), onDismiss, {
        onSave(service.copy(
            name = name.trim(), subtitle = subtitle.trim(), description = description.trim(),
            badgeText = badge.trim(), imageKey = picture, categoryId = categoryId, isPopular = featured, isActive = active,
            serviceType = type, requiresPlayerId = requiresId,
        ))
    }) {
        selectorControls()
        AppTextField(name, { name = it }, label = "نام خدمت", testTag = "catalog_service_name")
        AppTextField(subtitle, { subtitle = it }, label = "زیرعنوان")
        AppTextField(description, { description = it }, label = "توضیحات خدمت")
        AppTextField(badge, { badge = it }, label = "نشان روی کارت")
        if (service.id.isBlank()) {
            CatalogChoice("نوع خدمت", ServiceType.entries.map { it.name to it.persianLabel }, type.name,
                enabled, "catalog_service_kind") { selected ->
                val next = ServiceType.valueOf(selected)
                if (type != next) {
                    type = next
                    categoryId = ""
                    active = false
                    requiresId = next == ServiceType.GAME_TOPUP
                }
            }
            CatalogToggle("دریافت شناسهٔ بازیکن", requiresId, enabled && type == ServiceType.GAME_TOPUP) { requiresId = it }
        }
        CatalogChoice("دسته‌بندی", categoryChoices.map { it.id to it.title },
            categoryId, enabled, "catalog_service_category") { categoryId = it }
        CatalogChoice("تصویر تأییدشدهٔ موجود", catalogImageChoices(picture), picture,
            enabled, "catalog_service_image") { picture = it }
        CatalogMediaPicker(enabled, { uploading = it }) { picture = it }
        CatalogToggle("نمایش در خدمات محبوب", featured, enabled) { featured = it }
        CatalogToggle("فعال در فروشگاه", active, enabled, "catalog_service_active") { active = it }
        Text("با غیرفعال‌کردن خدمت، بسته‌ها و بنرهای وابسته کنار گذاشته می‌شوند.", style = ArianaTypography.Caption)
        if (service.id.isNotBlank()) Text("نوع خدمت و روش سفارش تغییر نمی‌کند.", style = ArianaTypography.Secondary)
    }
}

@Composable
internal fun CatalogProviderEditor(
    provider: TelecomProvider, enabled: Boolean, onDismiss: () -> Unit, onSave: (TelecomProvider) -> Unit,
) {
    var name by remember(provider) { mutableStateOf(provider.name) }
    var persian by remember(provider) { mutableStateOf(provider.persianName) }
    var active by remember(provider) { mutableStateOf(provider.isActive) }
    var code by remember(provider) { mutableStateOf(provider.code) }
    var colour by remember(provider) { mutableStateOf(provider.brandColorHex.toString(16).takeLast(6).padStart(6, '0')) }
    val codeKey = code.trim().uppercase(java.util.Locale.ROOT).takeIf { it.matches(Regex("[A-Z0-9_]{2,24}")) }
    val colourValue = colour.trim().removePrefix("#").takeIf { it.matches(Regex("[A-Fa-f0-9]{6}")) }?.toLongOrNull(16)?.or(0xFF000000L)
    CatalogEditorShell(if (provider.id.isBlank()) "افزودن اپراتور" else "ویرایش اپراتور",
        enabled && name.isNotBlank() && persian.isNotBlank() && (provider.id.isNotBlank() || codeKey != null) && colourValue != null, onDismiss, {
        onSave(provider.copy(name = name.trim(), persianName = persian.trim(), isActive = active,
            code = if (provider.id.isBlank()) checkNotNull(codeKey) else provider.code, brandColorHex = checkNotNull(colourValue)))
    }) {
        AppTextField(persian, { persian = it }, label = "نام نمایشی اپراتور", testTag = "catalog_provider_name")
        AppTextField(name, { name = it }, label = "نام انگلیسی", testTag = "catalog_provider_english")
        if (provider.id.isBlank()) AppTextField(code, { code = it }, label = "کد یکتای اپراتور", placeholder = "ABC", testTag = "catalog_provider_code")
        else Text("کد اتصال: ${provider.code}", style = ArianaTypography.Secondary)
        AppTextField(colour, { colour = it }, label = "رنگ کارت (کد ۶ رقمی)", placeholder = "1769CD")
        CatalogToggle("فعال در فروشگاه", active, enabled, "catalog_service_active") { active = it }
        Text("با غیرفعال‌کردن اپراتور، بسته‌های وابسته کنار گذاشته می‌شوند.", style = ArianaTypography.Caption)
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
        Text("با غیرفعال‌کردن دسته، خدمات و بسته‌های وابسته کنار گذاشته می‌شوند.", style = ArianaTypography.Caption)
    }
}

@Composable
internal fun CatalogBannerEditor(
    banner: Banner, games: List<GameService>, enabled: Boolean, onDismiss: () -> Unit, onSave: (Banner) -> Unit,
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
        AppTextField(title, { title = it }, label = "عنوان بنر", testTag = "catalog_banner_title")
        AppTextField(subtitle, { subtitle = it }, label = "زیرعنوان")
        AppTextField(badge, { badge = it }, label = "نشان روی بنر")
        CatalogChoice("تصویر تأییدشدهٔ موجود", catalogImageChoices(picture), picture,
            enabled, "catalog_banner_image") { picture = it }
        CatalogMediaPicker(enabled, { uploading = it }) { picture = it }
        CatalogChoice("خدمت مقصد", games.map { it.id to it.name }, target, enabled, "catalog_banner_target") { target = it }
        AppTextField(order, { order = it }, label = "ترتیب نمایش", keyboardType = KeyboardType.Number)
        CatalogToggle("فعال در صفحه اصلی", active, enabled) { active = it }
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
private fun CatalogEditorShell(
    title: String, enabled: Boolean, onDismiss: () -> Unit, onSave: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    com.example.ui.components.ReferenceDialog(title,onDismiss,actions={
        Button(onClick=onSave,enabled=enabled,modifier=Modifier.weight(1f).testTag("catalog_editor_save")){Text("ذخیره تغییرات")}
        TextButton(onClick=onDismiss){Text("انصراف")}
    }) { Column(verticalArrangement=Arrangement.spacedBy(12.dp),content=content) }
}

@Composable
private fun CatalogChoice(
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
                modifier = Modifier.fillMaxWidth().testTag(tag)
            ) { Text(selection) }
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
private fun CatalogToggle(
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
