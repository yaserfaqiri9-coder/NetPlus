package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography

/**
 * Reference Image 1 — Home Dashboard
 */
@Composable
fun HomeDashboardScreen(state: ArianaAppUiState, onOpenNotifications: () -> Unit, onOpenProfile: () -> Unit,
    onOpenWallet: () -> Unit, onOpenAddBalance: () -> Unit, onOpenTransactions: () -> Unit,
    onOpenOrders: () -> Unit, onOpenSupport: () -> Unit, onOpenAllServices: () -> Unit,
    onOpenGamesList: () -> Unit, onOpenGameDetails: (String) -> Unit, onOpenMobileRecharge: () -> Unit,
    onOpenInternetPackages: () -> Unit, onOpenAllPackages: () -> Unit = onOpenAllServices,
    onReferenceService: ((Int) -> Unit)? = null, onOpenMenu: (() -> Unit)? = null) {
    val user = (state.authState as? com.example.ui.AuthUiState.Authenticated)?.user ?: return
    var menu by remember { mutableStateOf(false) }
    val games = state.games.filter { it.isActive && it.isPopular }.take(3)
    val currency = state.wallet?.currency ?: user.currency
    if(menu) ReferenceDialog("منو", { menu = false }) {
        listOf("خانه" to {}, "گزارش مالی" to onOpenWallet, "تراکنش‌ها" to onOpenTransactions,
            "سفارش‌ها" to onOpenOrders, "افزایش موجودی" to onOpenAddBalance, "اعلان‌ها" to onOpenNotifications,
            "حساب کاربری" to onOpenProfile, "خدمات" to onOpenAllServices, "همهٔ بسته‌ها" to onOpenAllPackages, "پشتیبانی" to onOpenSupport).forEach { (label, action) ->
            TextButton(onClick = { menu = false; action() }, Modifier.fillMaxWidth()) { Text(label, Modifier.fillMaxWidth()) }
        }
    }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
        AppHeader(showLogoBrand = true, userName = user.fullName, unreadCount = state.notifications.count { !it.isRead },
            onNotificationsClick = onOpenNotifications, onProfileClick = onOpenProfile, onMenuClick = { if(onOpenMenu != null) onOpenMenu() else menu = true }, onReportClick = onOpenWallet)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            if (!state.isOnline) OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
            Column(Modifier.padding(horizontal = 16.dp)) {
                state.wallet?.let { BalanceCard(it.balanceMinor, currency, onOpenAddBalance, onCardClick = onOpenWallet) }
                Spacer(Modifier.height(12.dp))
                Text("خدمات", style = ArianaTypography.SectionHeading, modifier = Modifier.padding(bottom = 9.dp))
                ReferenceServiceGrid({ index -> if(onReferenceService != null) onReferenceService(index) else when(index) {
                    0, 1, 6 -> onOpenInternetPackages()
                    3 -> onOpenMobileRecharge()
                    4 -> onOpenGamesList()
                    5 -> state.games.firstOrNull { it.isActive && (it.id == "game_pubg" || it.name.contains("PUBG", true)) }?.let { onOpenGameDetails(it.id) } ?: onOpenGamesList()
                    else -> onOpenAllServices()
                } })
                Spacer(Modifier.height(15.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("بازی‌های محبوب", style = ArianaTypography.SectionHeading)
                    Text("مشاهده همه ‹", style = ArianaTypography.Secondary.copy(color = ArianaColors.PrimaryBlue), modifier = Modifier.clickable(onClick = onOpenGamesList))
                }
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    games.forEach { game -> GameCard(game, { onOpenGameDetails(game.id) }, Modifier.weight(1f), false) }
                }
            BannerCarousel(state.banners.filter { it.isActive }, { b -> when(b.targetGameId) {
                "game_internet" -> onOpenInternetPackages(); "game_recharge" -> onOpenMobileRecharge(); else -> onOpenGameDetails(b.targetGameId)
            } })
                TextButton(onOpenAllPackages, Modifier.testTag("home_all_packages")) { Text("همهٔ بسته‌ها") }
            }
        }
    }
}

/**
 * Reference Image 2 Left — Services Discovery Screen
 */
@Composable
fun ServicesDiscoveryScreen(
    state: ArianaAppUiState,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectCategory: (ServiceCategory) -> Unit,
    onOpenGamesList: () -> Unit,
    onOpenGameDetails: (String) -> Unit
) {
    val user = (state.authState as? com.example.ui.AuthUiState.Authenticated)?.user ?: return
    val unreadCount = state.notifications.count { !it.isRead }
    val activeCategories = state.categories.filter { it.isActive }.sortedBy { it.sortOrder }
    val popularGames = state.games.filter { it.isActive && it.isPopular }.take(3)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        AppHeader(
            title = "سلام، ${user.fullName} \uD83D\uDC4B",
            subtitle = "به NetPlus خوش آمدید",
            userName = user.fullName,
            unreadCount = unreadCount,
            showLogoBrand = false,
            onNotificationsClick = onOpenNotifications,
            onProfileClick = onOpenProfile
        )

        if (!state.isOnline) {
            OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = "خدمات دیجیتال بازی‌ها\nو شارژ مخابراتی",
            style = ArianaTypography.DisplayHero,
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)
        )

        Spacer(Modifier.height(18.dp))

        SearchBar(
            query = "",
            onQueryChange = {},
            readOnly = true,
            onClick = onOpenSearch,
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)
        )

        TextButton(
            onClick = onOpenSearch,
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal).testTag("view_all_packages")
        ) {
            Text("همهٔ بسته‌ها", style = ArianaTypography.BodyMedium.copy(color = ArianaColors.PrimaryBlue))
        }

        Spacer(Modifier.height(10.dp))

        // 4 Category icons matching Reference Image 2 Left
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArianaSpacing.ScreenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            activeCategories.take(4).forEach { cat ->
                ServiceCategoryCard(
                    category = cat,
                    onClick = { onSelectCategory(cat) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArianaSpacing.ScreenHorizontal),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "بازی‌های محبوب", style = ArianaTypography.SectionHeading)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenGamesList)
                    .padding(4.dp)
            ) {
                Text(
                    text = "مشاهده همه",
                    style = ArianaTypography.BodyMedium.copy(
                        color = ArianaColors.PrimaryBlue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = ArianaColors.PrimaryBlue,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArianaSpacing.ScreenHorizontal),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            popularGames.forEach { game ->
                GameCard(
                    game = game,
                    onClick = { onOpenGameDetails(game.id) },
                    modifier = Modifier.weight(1f),
                    tallMode = true
                )
            }
        }
    }
}

@Composable
fun GamesListScreen(
    state: ArianaAppUiState,
    initialCategorySlug: String?,
    onBack: () -> Unit,
    onSelectGame: (GameService) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember {
        mutableStateOf(
            state.categories.firstOrNull { it.slug == initialCategorySlug }?.id ?: "ALL"
        )
    }

    val categoryWindow=rememberCatalogWindow(state,"categories",mapOf("is_active" to "true"))
    val categories=(categoryWindow.rows.mapNotNull{it.category}+state.categories).distinctBy{it.id}.filter{it.isActive}
    val gameParams=mapOf("is_active" to "true","q" to searchQuery,
        "category_id" to selectedCategoryId.takeUnless{it=="ALL"}.orEmpty(),
        "category_slug" to if(selectedCategoryId=="ALL"&&initialCategorySlug!=null&&state.categories.none{it.slug==initialCategorySlug})initialCategorySlug else "")
    val gameWindow=rememberCatalogWindow(state,"games",gameParams)
    val gameRows=gameWindow.rows.mapNotNull{it.game}
    val filteredGames = remember(gameRows, searchQuery, selectedCategoryId) {
        gameRows.filter { game ->
            game.isActive &&
                (selectedCategoryId == "ALL" || game.categoryId == selectedCategoryId) &&
                (searchQuery.isBlank() ||
                    game.name.contains(searchQuery, ignoreCase = true) ||
                    game.subtitle.contains(searchQuery, ignoreCase = true))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AppHeader(title = "تمام بازی‌ها و خدمات", showBack = true, onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            Spacer(Modifier.height(8.dp))
            SearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "جستجوی نام بازی یا خدمت..."
            )
            Spacer(Modifier.height(12.dp))
            val tabs = listOf("همه") + categories.map { it.title }
            val activeIds = listOf("ALL") + categories.map { it.id }
            val selIdx = activeIds.indexOf(selectedCategoryId).coerceAtLeast(0)
            SegmentedControl(
                options = tabs,
                selectedIndex = selIdx,
                onSelect = { idx -> selectedCategoryId = activeIds.getOrElse(idx) { "ALL" } }
            )
            BusinessPageControls(categoryWindow)
            Spacer(Modifier.height(14.dp))
        }

        BusinessPageControls(gameWindow)
        if (filteredGames.isEmpty()&&!gameWindow.loading) {
            Box(modifier = Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(
                    title = "خدمتی یافت نشد",
                    subtitle = "عبارت جستجو یا دسته‌بندی را تغییر دهید.",
                    icon = Icons.Outlined.SportsEsports
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(
                    start = ArianaSpacing.ScreenHorizontal,
                    end = ArianaSpacing.ScreenHorizontal,
                    bottom = 24.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(19.dp)
            ) {
                items(filteredGames, key = { it.id }) { game ->
                    GameCard(
                        game = game,
                        onClick = { onSelectGame(game) },
                        tallMode = true
                    )
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onOpenGameDetails: (String) -> Unit,
    onOpenInternetPackages: () -> Unit,
    onOpenMobileRecharge: () -> Unit,
    onOpenCheckout: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val user = (state.authState as? com.example.ui.AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN

    val gamesWindow=rememberCatalogWindow(state,"games",mapOf("q" to query,"is_active" to "true"),enabled=query.isNotBlank())
    val providersWindow=rememberCatalogWindow(state,"telecom_providers",mapOf("q" to query,"is_active" to "true"),enabled=query.isNotBlank())
    val productsWindow=rememberCatalogWindow(state,"catalog_products",mapOf("q" to query,"visible" to "true"))
    val pageState=state.withCatalogRows(productsWindow.rows)
    val gameRows=gamesWindow.rows.mapNotNull{it.game}
    val providerRows=providersWindow.rows.mapNotNull{it.provider}
    val matchedGames = remember(query, gameRows) {
        if (query.isBlank()) emptyList()
        else gameRows.filter {
            it.isActive && (it.name.contains(query, true) || it.subtitle.contains(query, true) || it.description.contains(query, true))
        }
    }
    val matchedProviders = remember(query, providerRows) {
        if (query.isBlank()) emptyList()
        else providerRows.filter {
            it.isActive && (it.name.contains(query, true) || it.persianName.contains(query, true) || it.code.contains(query, true))
        }
    }
    val activeGames = (pageState.games+gameRows).distinctBy{it.id}.filter { it.isActive }.associateBy { it.id }
    val activeProviderIds = (pageState.providers+providerRows).distinctBy{it.id}.filter { it.isActive }.map { it.id }.toSet()
    val matchedProducts = remember(query, pageState.products, activeGames) {
        val term = query.trim()
        pageState.products.filter {
            val game = activeGames[it.gameId]
            game != null && it.isVisibleInCatalog() &&
                (term.isBlank() || it.title.contains(term, true) || it.subtitle.contains(term, true) || it.description.contains(term, true) ||
                    it.amountLabel.contains(term, true) || game.name.contains(term, true))
        }.sortedBy { it.sortOrder }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AppHeader(title = if (query.isBlank()) "همهٔ بسته‌ها" else "جستجو", showBack = true, onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal)) {
            Spacer(Modifier.height(8.dp))
            SearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "جستجو در بازی‌ها، اپراتورها و بسته‌ها..."
            )
            Spacer(Modifier.height(12.dp))
        }

        if (!state.isOnline) {
            OfflineIndicator(lastSyncEpochMs = state.localPrefs.lastSyncEpochMs)
        }

        if(query.isNotBlank()) {
            Text("بازی‌ها و خدمات",Modifier.padding(horizontal=16.dp));BusinessPageControls(gamesWindow)
            Text("اپراتورها",Modifier.padding(horizontal=16.dp));BusinessPageControls(providersWindow)
        }
        BusinessPageControls(productsWindow)
        if (matchedGames.isEmpty() && matchedProviders.isEmpty() && matchedProducts.isEmpty() && !productsWindow.loading && !gamesWindow.loading && !providersWindow.loading) {
            Box(modifier = Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(
                    title = if (query.isBlank()) "بسته‌ای برای نمایش نیست" else "نتیجه‌ای یافت نشد",
                    subtitle = if (query.isBlank()) "بسته‌ها پس از آماده‌شدن اینجا نمایش داده می‌شوند."
                        else "هیچ بازی، اپراتور یا بسته‌ای با عبارت «$query» پیدا نشد.",
                    icon = Icons.Outlined.SearchOff
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.testTag("storefront_catalog_list"),
                contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (matchedGames.isNotEmpty()) {
                    item {
                        Text("بازی‌ها و خدمات", style = ArianaTypography.SectionHeading)
                    }
                    items(matchedGames, key = { "g_${it.id}" }) { game ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    when (game.serviceType) {
                                        ServiceType.MOBILE_RECHARGE -> onOpenMobileRecharge()
                                        ServiceType.INTERNET_PACKAGE -> onOpenInternetPackages()
                                        else -> onOpenGameDetails(game.id)
                                    }
                                },
                            shape = RoundedCornerShape(18.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GameThumbnail(
                                    imageKey = game.imageKey,
                                    title = game.name,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(game.name, style = ArianaTypography.CardTitle)
                                    Text(game.description, style = ArianaTypography.Secondary, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                if (matchedProviders.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("شبکه‌های مخابراتی", style = ArianaTypography.SectionHeading)
                    }
                    items(matchedProviders, key = { "pr_${it.id}" }) { prov ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onOpenInternetPackages),
                            shape = RoundedCornerShape(16.dp),
                            color = ArianaColors.Surface,
                            border = BorderStroke(1.dp, ArianaColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(prov.brandColorHex)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(prov.code.take(2), color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(prov.persianName, style = ArianaTypography.CardTitle)
                            }
                        }
                    }
                }

                if (matchedProducts.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("بسته‌ها و محصولات", style = ArianaTypography.SectionHeading)
                    }
                    items(matchedProducts, key = { "pd_${it.id}" }) { product ->
                        val game = activeGames[product.gameId]
                        val allowed = product.isAvailableForPurchase(currency, game, activeProviderIds)
                        ProductPackageCard(
                            product = product,
                            currency = currency,
                            onBuyClick = {
                                if (allowed && state.isOnline) {
                                    if (game?.serviceType == ServiceType.MOBILE_RECHARGE) onOpenMobileRecharge()
                                    else onOpenCheckout(product.id)
                                }
                            },
                            buyEnabled = state.isOnline,
                            saleAvailable = allowed
                        )
                    }
                }
            }
        }
    }
}
