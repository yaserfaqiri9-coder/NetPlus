package com.example.ui.screens

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.data.repository.CatalogEntry
import com.example.ui.components.*
import com.example.ui.navigation.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography

// Home lists the same visible catalog as Services, including entries without a sale price.
internal fun homeServices(rows: List<CatalogEntry>): List<GameService> =
    rows.asSequence().filter { it.category?.isActive != false }.mapNotNull { it.game }
        .filter { it.isActive && !it.isCountryPackage() }.distinctBy { it.id }.sortedWith(compareBy<GameService> { it.homeOrder }.thenBy {
            when {
                it.serviceType == ServiceType.INTERNET_PACKAGE -> 0
                it.marketKind == "voice" || "مکالمه" in it.name -> 1
                "اجتماعی" in it.name || "تیک" in it.name -> 2
                it.serviceType == ServiceType.MOBILE_RECHARGE -> 3
                "ایمو" in it.name -> 4
                "پابجی" in it.name -> 5
                "بین‌المللی" in it.name -> 6
                "گیفت" in it.name || "ابزار" in it.name -> 7
                "پیامک" in it.name -> 9
                "فری" in it.name -> 10
                else -> 8
            }
        }).toList()

@Composable
internal fun Storefront(state: ArianaAppUiState, user: UserProfile, navigate: (Any) -> Unit) {
    val wallet = state.wallet?.takeIf { it.userId == user.id }
    val catalog = rememberCatalogWindow(state, "games", mapOf("is_active" to "true"))
    val ads = rememberCatalogWindow(state, "banners", mapOf("is_active" to "true"))
    val games = remember(catalog.rows) { homeServices(catalog.rows) }
    val configured = homeBanners(ads.rows.mapNotNull { it.banner })
    val banners = remember(configured, ads.loading) {
        if (configured.isNotEmpty() || ads.loading) configured else novaCards
    }
    val missing = configured.map { it.targetGameId }.distinct().filter { id -> games.none { it.id == id } }
    val targets = if (missing.isEmpty()) emptyList() else rememberCatalogWindow(state, "games",
        mapOf("ids" to missing.joinToString(","), "is_active" to "true")).rows
        .filter { it.category?.isActive != false }.mapNotNull { it.game }.filter { it.isActive }
    val pending = state.userOrders.firstOrNull { it.userId == user.id &&
        (it.status == OrderStatus.PENDING || it.status == OrderStatus.PROCESSING) }
    Page(null) {
        Row(Modifier.fillMaxWidth().padding(bottom = 9.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.5.dp)) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { navigate(RouteProfile) }, verticalAlignment = Alignment.CenterVertically) {
                CustomerAvatar(user)
                CustomerLabel(user.fullName.ifBlank { "حساب من" }, Modifier, bold = true, max = 2)
            }
            val unread = state.notifications.count { !it.isRead && it.userId == user.id }
            Box(Modifier.size(48.dp).clickable { navigate(RouteNotifications) }, contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.jn_line_bell), "اعلان‌ها", Modifier.size(22.dp))
                if (unread > 0) CustomerLabel(unread.toString(), Modifier.align(Alignment.TopStart).offset(y = (-2).dp)
                    .background(Color(0xffee3b31), CircleShape).padding(horizontal = 5.dp), 10, color = Color.White)
            }
            Box(Modifier.size(48.dp).testTag("customer_add_balance")
                .clickable(enabled = state.isOnline && wallet != null) { navigate(RouteAddBalance) },
                contentAlignment = Alignment.Center) { FinanceIcon(false, Modifier) }
            BlueSquare(R.drawable.jn_line_grid, "منو") { navigate(RouteMenu) }
        }
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        var hidden by rememberSaveable(user.id) { mutableStateOf(false) }
        if (banners.isNotEmpty()) HomePromotions(banners, games + targets, navigate)
        Paper {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = { hidden = !hidden }) {
                    Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        if (hidden) "نمایش موجودی" else "پنهان کردن موجودی", tint = LinkBlue)
                }
                Column(Modifier.weight(1f)) {
                    CustomerLabel("موجودی کیف پول", color = ArianaColors.TextSecondary)
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("customer_balance")
                        .clickable(role = Role.Button) { navigate(RouteWallet) }, contentAlignment = Alignment.CenterStart) {
                        CustomerLabel(when {
                            hidden -> "••••••"
                            wallet == null -> "موجودی دریافت نشد"
                            else -> "\u2066" + moneyCode(wallet.balanceMinor, wallet.currency) + "\u2069"
                        }, size = 16, bold = true)
                    }
                }
                TextButton(onClick = { navigate(RouteFinance) }, modifier = Modifier.widthIn(max = 100.dp)
                    .semantics { contentDescription = "مشاهده گزارش مالی" }) {
                    CustomerLabel("مشاهده همه", color = LinkBlue, align = TextAlign.Center)
                }
            }
        }
        BlueAction("شارژ افغانستان") { navigate(RouteDomesticRecharge) }
        if (catalog.loading && games.isEmpty()) LoadingState()
        StoreTiles(games.serviceTiles(navigate), home = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { navigate(RouteServices) }) { CustomerLabel("همهٔ خدمات", color = LinkBlue) }
            TextButton(onClick = { navigate(RouteSearch) }) { CustomerLabel("جستجوی بسته‌ها", color = LinkBlue) }
        }
        if (pending != null) CustomerGroup {
            CustomerRowLink("پیگیری سفارش", Icons.Outlined.Schedule,
                pending.packageLabel + " · " + pending.status.persianLabel) { navigate(RouteOrderDetails(pending.id)) }
        }
        if (catalog.next != null || catalog.page > 0 || catalog.error != null) BusinessPageControls(catalog)
        if (ads.error != null) BusinessPageControls(ads)
        val news=state.notifications.filter{it.userId==user.id}.take(3)
        if(news.isNotEmpty()){
            Text("تازه‌ها",style=ArianaTypography.SectionHeading)
            CustomerGroup{news.forEach{item->CustomerRowLink(item.title,Icons.Outlined.Notifications,item.body){navigate(RouteNotifications)}}}
        }
        NovatechCredit()
    }
}

@Composable
private fun FinanceIcon(wallet: Boolean, modifier: Modifier) {
    val data = if (wallet) "M20 8V4L5 5a2 2 0 0 0 0 4h16v11H5a2 2 0 0 1 -2 -2V7m18 5h-5v5h5"
        else "M2 9L12 4l10 5H2Zm3 3v6m5-6v6m4-6v6m5-6v6M2 21h20"
    val path = remember(data) { androidx.compose.ui.graphics.vector.PathParser().parsePathString(data).toPath() }
    Canvas(modifier.then(if (wallet) Modifier.offset(y = (-3).dp) else Modifier).size(25.dp).semantics { if (!wallet) contentDescription = "افزایش موجودی" }) {
        scale(size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, LinkBlue, style = Stroke(1.7f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round))
            if (wallet) drawCircle(LinkBlue, 1f, androidx.compose.ui.geometry.Offset(18f, 14.5f))
        }
    }
}

@Composable
internal fun StoreTiles(tiles: List<CatalogTile>, home: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp) 2 else 3
        val cell = (maxWidth - 7.dp * (columns - 1)) / columns
        val side = (cell * if (home) 1f else .848f).coerceAtLeast(98.dp)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { tile ->
                        Column(Modifier.weight(1f).heightIn(min = side).clip(RoundedCornerShape(10.dp))
                            .background(SoftField).border(1.dp, ArianaColors.Divider, RoundedCornerShape(10.dp))
                            .clickable(enabled = tile.action != null, role = Role.Button) { tile.action?.invoke() }
                            .padding(start = 4.dp, end = 4.dp, top = 3.dp, bottom = 5.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly) {
                            Text(tile.title, style = customerStyle(14, color = CustomerTextColor).copy(
                                lineHeight = 21.sp, textAlign = TextAlign.Center))
                            val art = tile.artwork?.let { painterResource(it) }
                            val size = Modifier.size(if (home) (cell * .50f).coerceIn(46.dp, 64.dp) else (side - 8.dp) * .568f)
                            if (tile.imageUrl != null) AsyncImage(tile.imageUrl, null, size, error = art, placeholder = art, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
                            else if (tile.artwork != null) Image(
                                androidx.compose.ui.graphics.ImageBitmap.imageResource(tile.artwork), null, size,
                                filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun CustomerAccountMenu(back: () -> Unit, navigate: (Any) -> Unit, onLogout: (() -> Unit)?) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding()) {
        CustomerHeader("حساب من", back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CustomerGroup {
                CustomerRowLink("اطلاعات کاربر", Icons.Outlined.Badge, "نمایش نام و شناسهٔ حساب") { navigate(RouteIdentity) }
                HorizontalDivider(color = ArianaColors.Divider)
                CustomerRowLink("حساب کاربری", Icons.Outlined.Person, "ویرایش مشخصات و تنظیمات امنیتی") { navigate(RouteProfile) }
                HorizontalDivider(color = ArianaColors.Divider)
                CustomerRowLink("اعلان‌ها", Icons.Outlined.Notifications) { navigate(RouteNotifications) }
                HorizontalDivider(color = ArianaColors.Divider)
                CustomerRowLink("پشتیبانی", Icons.Outlined.SupportAgent) { navigate(RouteSettingsSupport("support")) }
            }
            Text("خدمات و گزارش‌ها", style = ArianaTypography.SectionHeading, color = CustomerInk)
            CustomerGroup {
                listOf(
                    Triple("گزارش مالی", Icons.Outlined.Receipt, RouteFinance),
                    Triple("حواله", Icons.Outlined.Send, RouteHawala),
                    Triple("همهٔ بسته‌ها", Icons.Outlined.Search, RouteSearch)
                ).forEachIndexed { index, (name, icon, route) ->
                    if (index > 0) HorizontalDivider(color = ArianaColors.Divider)
                    CustomerRowLink(name, icon) { navigate(route) }
                }
            }
            if (onLogout != null) SecondaryButton("خروج از حساب مشتری", { confirm = true }, tint = ArianaColors.Error)
        }
    }
    if (confirm && onLogout != null) ConfirmationDialog("خروج از حساب", "از حساب خود خارج می‌شوید؟", "خروج",
        isDestructive = true, onConfirm = { confirm = false; onLogout() }, onDismiss = { confirm = false })
}

internal val novaCards = listOf("طراحی وب‌سایت", "ساخت اپلیکیشن", "نرم‌افزار مدیریتی").mapIndexed { index, title ->
    Banner("nova32-$index", "نواتیک • $title", "", "", "", "", index, true)
}
private val novaArt = listOf(R.drawable.nova32_web, R.drawable.nova32_mobile, R.drawable.nova32_business)

internal fun homeBanners(rows: List<Banner>) = rows.filter { it.isActive }
    .sortedWith(compareBy<Banner> { it.sortOrder }.thenBy { it.id }).distinctBy { it.id }.take(5)

@Composable
internal fun HomePromotions(banners: List<Banner>, games: List<GameService>, navigate: (Any) -> Unit) {
    val pager = rememberPagerState(pageCount = { banners.size })
    var paused by rememberSaveable { mutableStateOf(false) }
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(banners, paused, pager.settledPage, dragging) {
        if (banners.size > 1 && !paused && !dragging) {
            delay(6000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.settledPage + 1) % banners.size)
        }
    }
    val scope = rememberCoroutineScope()
    Column {
        HorizontalPager(state = pager, modifier = Modifier.testTag("home_promotions").clip(RoundedCornerShape(11.dp))) { index ->
            val ad = banners[index]
            if (banners === novaCards) {
                val uri = androidx.compose.ui.platform.LocalUriHandler.current
                Image(painterResource(novaArt[index]), ad.title, Modifier.fillMaxWidth().aspectRatio(2.55f)
                    .clickable(role = Role.Button, onClickLabel = "وب‌سایت نواتیک") {
                        runCatching { uri.openUri("https://novatechsoft.com/") }
                    }, contentScale = ContentScale.Fit)
                return@HorizontalPager
            }
            val target = games.firstOrNull { it.id == ad.targetGameId }
            val frame = Modifier.fillMaxWidth().then(if (target == null) Modifier else Modifier.clickable(
                role = Role.Button, onClickLabel = target.name) { target.tile(navigate).action?.invoke() })
            val url = com.example.data.remote.catalogArtworkUrl(ad.imageKey)
            if (url != null) AsyncImage(url, ad.title, frame.aspectRatio(2.55f), contentScale = ContentScale.Fit,
                error = painterResource(R.drawable.jahan_orbit))
            else BoxWithConstraints(frame) {
                val width = maxWidth
                val height = minOf(width / 2.55f, (width + 30.dp) * .36f)
                Box(Modifier.fillMaxWidth().heightIn(min = height).drawBehind {
                    val origin = androidx.compose.ui.geometry.Offset(size.width * .4f, size.height * .38f)
                    val gradient = Brush.radialGradient(0f to Color(0xff63349a), .46f to Color(0xff3a1c66),
                        .92f to Color(0xff201538), center = origin, radius = size.width * .84853f)
                    scale(1f, size.height / size.width * .62f / .6f, origin) {
                        drawCircle(gradient, radius = size.width, center = origin)
                    }
                }) {
                    Column(Modifier.align(Alignment.CenterStart).padding(width * .06f).width(width * .61f).offset(y = 1.dp)) {
                        Text(ad.badge.ifBlank { "JAHAN NET" }, Modifier.offset(y = (-2).dp), style = customerStyle(10, color = Color.White)
                            .copy(letterSpacing = 2.sp))
                        CustomerLabel(ad.title, Modifier.padding(vertical = 5.dp), 17, true, Color.White, max = 2)
                        if (ad.subtitle.isNotBlank()) CustomerLabel(ad.subtitle, size = 12, color = Color.White, max = 2)
                    }
                    val shape = RoundedCornerShape(12.dp)
                    Box(Modifier.align(Alignment.TopEnd).offset(x = -(width * .09f), y = height * .1f - .5.dp)
                        .size(width * .22f, height * .93f).rotate(-10f).shadow(9.dp, shape)
                        .background(Color(0xfffcfeff)).border(3.dp, Color(0xffa7aec8), shape)) {
                        Spacer(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).fillMaxWidth(.29f)
                            .height(4.dp).background(Color(0xff293043), CircleShape))
                        val slideArt = if (ad.id == "service:" + ad.targetGameId) target?.tile(navigate)?.artwork else null
                        if (slideArt == null) {
                            Image(painterResource(R.drawable.jahan_orbit), null, Modifier.align(Alignment.Center).fillMaxWidth(.8f))
                        } else {
                            Column(Modifier.align(Alignment.Center).fillMaxWidth(.82f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(painterResource(slideArt), null, Modifier.size(width * .136f))
                                CustomerLabel("جهان نت", Modifier.padding(top = 5.dp), 10, true, LinkBlue, TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().height(26.dp).semantics {
                customActions = listOf(CustomAccessibilityAction(if (paused) "پخش بنرها" else "توقف بنرها") { paused = !paused; true })
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                repeat(banners.size) { i ->
                    val current = pager.currentPage == i
                    Box(Modifier.padding(horizontal = 2.dp).size(if (current) 10.dp else 7.dp)
                        .background(if (current) Color(0xff2998e5) else Color(0xffb9bdc0), CircleShape)
                        .semantics { contentDescription = if (current) { if (paused) "پخش بنرها" else "توقف بنرها" } else banners[i].title }
                        .clickable(onClickLabel = banners[i].title) {
                            if (current) paused = !paused else scope.launch { pager.animateScrollToPage(i) }
                        })
                }
            }
        }
    }
}
