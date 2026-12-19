package com.example.ui.components

import com.example.ui.theme.JahanStyle

import com.example.ui.screens.receipt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography
import com.example.ui.theme.JahanFontFamily
import kotlinx.coroutines.launch

@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "جستجوی بازی، بسته یا خدمت...",
    onClick: (() -> Unit)? = null,
    readOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(JahanStyle.ControlShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .testTag("search_bar"),
        shape = JahanStyle.ControlShape,
        color = ArianaColors.SurfaceSubtle,
        border = BorderStroke(1.dp, ArianaColors.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth().heightIn(min = 48.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (readOnly) {
                Text(
                    text = query.ifBlank { placeholder },
                    style = ArianaTypography.Body.copy(
                        color = if (query.isBlank()) ArianaColors.TextMuted else ArianaColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = ArianaTypography.Body.copy(color = ArianaColors.TextMuted),
                            maxLines = 1
                        )
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = ArianaTypography.Body.copy(color = ArianaColors.TextPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (query.isNotEmpty() && !readOnly) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "پاک کردن",
                        tint = ArianaColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "جستجو",
                    tint = ArianaColors.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun BannerCarousel(banners: List<Banner>, onBannerClick: (Banner) -> Unit, modifier: Modifier = Modifier) {
    if (banners.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { banners.size })
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Column(modifier.fillMaxWidth()) {
        HorizontalPager(state = pagerState, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp) { index ->
            val banner = banners[index]
            Box(Modifier.fillMaxWidth().height(146.dp).clip(RoundedCornerShape(18.dp)).background(ArianaColors.PrimaryBlue)
                .clickable { onBannerClick(banner) }.testTag("promo_banner_$index")) {
                val remote = com.example.data.remote.catalogArtworkUrl(banner.imageKey)
                if (remote != null) coil.compose.AsyncImage(remote, banner.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Image(painterResource(com.example.R.drawable.ref_hero), null,
                    Modifier.align(Alignment.CenterEnd).size(216.2.dp, 175.2.dp), contentScale = ContentScale.FillBounds)
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
                    0f to Color.Transparent, .32f to Color(0x160B70DA), .60f to Color(0xEB0B70DA), .72f to Color(0xFF086BD4), 1f to Color(0xFF086BD4))))
                Column(Modifier.align(Alignment.CenterStart).padding(16.dp).fillMaxWidth(.65f)) {
                    Text(banner.title, style = ArianaTypography.ScreenTitle.copy(fontSize = 19.sp, lineHeight = 27.5.sp, color = Color.White))
                    Spacer(Modifier.height(7.dp))
                    Text(banner.subtitle, style = ArianaTypography.Secondary.copy(fontSize = 11.sp, color = Color.White))
                    Spacer(Modifier.height(9.dp))
                    Surface(shape = RoundedCornerShape(20.dp), color = Color.White) {
                        Text("مشاهده خدمات  ‹", style = ArianaTypography.Secondary.copy(color = Color(0xFF0B66C8), fontWeight = FontWeight.Medium), modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(20.dp), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            banners.indices.forEach { index -> Box(Modifier.width(if(pagerState.currentPage == index) 14.dp else 5.dp).height(5.dp).clip(CircleShape)
                .background(if(pagerState.currentPage == index) ArianaColors.PrimaryBlue else Color(0xFFCBD5E1))
                .clickable { scope.launch { pagerState.animateScrollToPage(index) } }) }
        }
    }
}

@Composable
fun ServiceCategoryCard(
    category: ServiceCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bgColor, iconColor, icon) = when (category.type) {
        CategoryType.GAMES -> Triple(ArianaColors.CategoryGamesBg, ArianaColors.CategoryGamesIcon, Icons.Outlined.SportsEsports)
        CategoryType.INTERNET -> Triple(ArianaColors.CategoryInternetBg, ArianaColors.CategoryInternetIcon, Icons.Outlined.Wifi)
        CategoryType.RECHARGE -> Triple(ArianaColors.CategoryRechargeBg, ArianaColors.CategoryRechargeIcon, Icons.Outlined.Call)
        CategoryType.OTHER -> Triple(ArianaColors.CategoryOtherBg, ArianaColors.CategoryOtherIcon, Icons.Outlined.GridView)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("category_${category.slug}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = category.title,
                tint = iconColor,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = category.title,
            style = ArianaTypography.Caption.copy(
                color = ArianaColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            ),
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 16.sp
        )
    }
}

@Composable
fun GameCard(game: GameService, onClick: () -> Unit, modifier: Modifier = Modifier, tallMode: Boolean = false) {
    Column(modifier.clip(RoundedCornerShape(13.dp)).background(Color.White).clickable(onClick = onClick)
        .testTag("game_card_${game.id}")) {
        GameThumbnail(game.imageKey, game.name, Modifier.fillMaxWidth().height(if(tallMode) 90.dp else 80.dp))
        Text(game.name, style = ArianaTypography.Caption.copy(fontSize = 11.sp, color = ArianaColors.TextPrimary),
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 9.dp), maxLines = 2)
    }
}

@Composable
fun GameHeroImage(game: GameService, isFavorite: Boolean, onBack: () -> Unit, onToggleFavorite: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) {
        AppHeader(title = if(game.id == "game_pubg") "خرید UC پابجی" else game.name, showBack = true, onBack = onBack)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp))) {
                if(game.id == "game_pubg" && game.imageKey in listOf("pubg","np_pubg")) Image(painterResource(com.example.R.drawable.ref_hero), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else GameThumbnail(game.imageKey, game.name, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xB00B244F)))))
                Column(Modifier.align(Alignment.CenterStart).padding(18.dp)) {
                    Text(if(game.id == "game_pubg") "خرید UC پابجی" else game.name, style = ArianaTypography.ScreenTitle.copy(fontSize = 20.sp, color = Color.White))
                    Text("بسته‌های اعتبار بازی", style = ArianaTypography.Secondary.copy(color = Color.White))
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(shape = JahanStyle.CardShape, border = BorderStroke(1.dp, ArianaColors.Border), color = Color.White) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GameThumbnail(game.imageKey, game.name, Modifier.size(47.dp).clip(RoundedCornerShape(10.dp)))
                    Spacer(Modifier.width(12.dp))
                    Text(game.name, style = ArianaTypography.CardTitle, modifier = Modifier.weight(1f))
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                        Icon(if(isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, "علاقه‌مندی", tint = ArianaColors.PrimaryBlue, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

internal fun ProductPackage.isVisibleInCatalog(): Boolean = catalogVisible

internal fun ProductPackage.isAvailableForPurchase(
    currency: Currency, game: GameService?, activeProviderIds: Set<String>
): Boolean = catalogVisible && isActive && priceFor(currency) > 0 && game != null && game.id == gameId && game.isActive &&
    (game.serviceType != ServiceType.INTERNET_PACKAGE || providerId != null) &&
    (providerId == null || providerId in activeProviderIds)

@Composable
fun ProductPackageCard(product: ProductPackage, currency: Currency, onBuyClick: () -> Unit, modifier: Modifier = Modifier,
    buyEnabled: Boolean = true, saleAvailable: Boolean = product.isActive && product.priceFor(currency) > 0,
    network: com.example.domain.model.TelecomProvider? = null) {
    val price = product.priceFor(currency)
    val saleEnabled = product.isActive && price > 0 && saleAvailable
    val priceText = if(!product.isActive && product.catalogVisible) "قیمت پیشنهادی: " + (if(price > 0) formatCurrencyAmount(price,currency) else "تعیین نشده")
        else if(price > 0) formatCurrencyAmount(price,currency) else "قیمت تعیین نشده"
    var specs by remember(product.id) { mutableStateOf(false) }
    if(specs) ReferenceDialog(product.title, { specs = false }, Modifier.testTag("catalog_package_dialog_${product.id}"), actions = {
        TextButton(onClick = { specs = false }, modifier = Modifier.fillMaxWidth()) { Text("بستن") }
    }) {
        CatalogPackageArtwork(product, Modifier.size(70.dp),network)
        if(product.amountLabel.isNotBlank()) Text("مقدار بسته: ${product.amountLabel}")
        product.validityLabel?.takeIf { it.isNotBlank() }?.let { Text("اعتبار: $it") }
        if(product.description.isNotBlank()) Text(product.description)
        Text(priceText, fontWeight = FontWeight.Medium)
        if(!saleEnabled) Text("فروش غیرفعال", color = ArianaColors.TextSecondary)
    }
    Surface(modifier.fillMaxWidth(), shape = JahanStyle.CardShape, color = Color.White, border = BorderStroke(1.dp, ArianaColors.Border)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            CatalogPackageArtwork(product, Modifier.size(62.dp,60.dp),network)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable { specs = true }.testTag("catalog_package_details_${product.id}"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(formatLatinCatalogLabel(product.title), style = ArianaTypography.CardTitle.copy(fontSize = 17.sp, lineHeight = 23.sp,
                    textDirection = if(product.title.any { it in '\u0600'..'\u06ff' }) androidx.compose.ui.text.style.TextDirection.Content else androidx.compose.ui.text.style.TextDirection.Ltr))
                Text(priceText, style = ArianaTypography.Secondary.copy(color = ArianaColors.PrimaryBlue, fontSize = 13.sp))
                if(!product.validityLabel.isNullOrBlank()) Text(product.validityLabel.orEmpty(), style = ArianaTypography.Caption)
            }
            Spacer(Modifier.width(5.dp))
            Button(onClick = { if(saleEnabled && buyEnabled) onBuyClick() }, enabled = saleEnabled && buyEnabled,
                shape = JahanStyle.ControlShape, contentPadding = PaddingValues(horizontal = if(saleEnabled) 14.dp else 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min=44.dp).testTag("buy_package_${product.id}")) {
                Text(if(saleEnabled) "خرید" else "فروش غیرفعال", style = ArianaTypography.BodyMedium.copy(color = if(saleEnabled && buyEnabled) Color.White else ArianaColors.TextSecondary, fontSize = if(saleEnabled) 13.sp else 10.sp))
            }
        }
    }
}

@Composable
fun StatusIndicator(
    status: OrderStatus,
    modifier: Modifier = Modifier
) {
    val (color, icon) = when (status) {
        OrderStatus.COMPLETED -> ArianaColors.Success to Icons.Filled.CheckCircle
        OrderStatus.PROCESSING, OrderStatus.PENDING -> ArianaColors.Pending to Icons.Filled.Schedule
        OrderStatus.CANCELLED -> ArianaColors.Error to Icons.Filled.Cancel
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = status.persianLabel,
            tint = color,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = status.persianLabel,
            style = ArianaTypography.Caption.copy(
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        )
    }
}

@Composable
fun OrderCard(order: Order, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).clickable(onClick = onClick).testTag("order_card_${order.id}"),
        shape = JahanStyle.CardShape, color = Color.White, border = BorderStroke(1.dp, ArianaColors.Border)) {
        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameThumbnail(order.imageKey, order.productTitle, Modifier.size(53.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(order.productTitle, style = ArianaTypography.CardTitle.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(order.packageLabel, style = ArianaTypography.Caption)
                Text("#${order.orderNumber}", style = ArianaTypography.Caption)
            }
            val color = when(order.status) { OrderStatus.COMPLETED -> ArianaColors.Success; OrderStatus.CANCELLED -> ArianaColors.Error; else -> ArianaColors.Pending }
            Text(order.status.persianLabel, style = ArianaTypography.Caption.copy(fontSize = 10.sp, color = color),
                modifier = Modifier.background(color.copy(alpha = .09f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 4.dp))
        }
    }
}

@Composable
fun TransactionRow(tx: LedgerTransaction, modifier: Modifier = Modifier) {
    var details by remember { mutableStateOf(false) }
    if(details) ReferenceDialog(tx.type.persianLabel, { details = false }) {
        com.example.ui.screens.JahanReceipt(tx.receipt())
        Text(tx.notes)
        Text(formatPersianDateTime(tx.createdAtEpochMs))
        Text("پس از تراکنش: ${formatCurrencyAmount(tx.balanceAfterMinor, tx.currency)}")
        Text("مرجع: ${tx.referenceId}")
    }
    Row(modifier.fillMaxWidth().background(Color.White).clickable { details = true }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(painterResource(if(tx.isCredit) com.example.R.drawable.jn_wallet else com.example.R.drawable.jn_games), null,
            Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFFEEF5FD)).padding(2.dp))
        Column(Modifier.weight(1f)) {
            Text(tx.type.persianLabel, style = ArianaTypography.BodyMedium.copy(fontSize = 13.sp))
            Text(formatPersianDateTime(tx.createdAtEpochMs), style = ArianaTypography.Caption)
        }
        Text(formatCurrencyAmount(tx.signedAmountMinor, tx.currency, true), style = ArianaTypography.Secondary.copy(
            fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if(tx.isCredit) ArianaColors.Success else ArianaColors.Error))
    }
}
