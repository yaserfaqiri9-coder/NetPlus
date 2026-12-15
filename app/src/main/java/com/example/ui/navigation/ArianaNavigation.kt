package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.example.ui.components.LocalReferenceMenu
import com.example.ui.components.ReferenceDialog
import com.example.ui.components.AppHeader
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.remote.AccountAssistanceOperator
import com.example.data.remote.JahanConfig
import com.example.data.repository.BackendMode
import com.example.domain.model.CategoryType
import com.example.domain.model.UserRole
import com.example.ui.ArianaViewModel
import com.example.ui.AuthUiState
import com.example.ui.components.BottomNavTab
import com.example.ui.components.BottomNavigation
import com.example.ui.screens.*
import com.example.ui.theme.ArianaColors
import kotlinx.serialization.Serializable

// --- Type-Safe Navigation Routes ---

@Serializable data object RouteWelcome
@Serializable data object RouteIdentity
@Serializable data object RouteGuestStore
@Serializable data object RouteLogin
@Serializable data object RouteRegister

@Serializable data object RouteHome
@Serializable data object RouteServices
@Serializable data object RouteWallet
@Serializable data object RouteOrders
@Serializable data object RouteProfile

@Serializable data class RouteGamesList(val categorySlug: String? = null)
@Serializable data class RouteGameDetails(val gameId: String)
@Serializable data class RouteCheckout(
    val productId: String,
    val customAmountMinor: Long? = null,
    val initialRecipient: String? = null
)
@Serializable data class RouteOrderConfirmation(val orderId: String)
@Serializable data class RouteOrderDetails(val orderId: String)
@Serializable data object RouteAddBalance
@Serializable data object RouteTransactions
@Serializable data object RouteMobileRecharge
@Serializable data object RouteInternetPackages
@Serializable data class RouteReferenceCategory(val index: Int)
@Serializable data object RouteSearch
@Serializable data object RouteMenu
@Serializable data object RouteFinance
@Serializable data object RouteNetwork
@Serializable data object RouteNotifications
@Serializable data class RouteSettingsSupport(val section: String = "account")

// --- Admin Routes ---
@Serializable data object RouteAdminDashboard
@Serializable data object RouteAdminUsers
@Serializable data class RouteAdminUserDetail(val userId: String)
@Serializable data object RouteAdminDeposits
@Serializable data class RouteAdminOrders(val initialFilter: String = "ALL")
@Serializable data class RouteAdminOrderDetail(val orderId: String)
@Serializable data object RouteAdminCatalog
@Serializable data object RouteAdminReports
@Serializable data object RouteAdminBroadcastSettings
@Serializable data object RouteHawala
@Serializable data object RouteAdminHawala
@Serializable data object RouteAdminPaymentMethods

@Composable
fun ArianaAppRoot(viewModel: ArianaViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingProduct by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    when (val auth = state.authState) {
        AuthUiState.Loading -> {
            SplashScreen()
        }
        AuthUiState.Unauthenticated -> {
            val authNavController = rememberNavController()
            val privateManagerOnboarding = state.backendMode == BackendMode.LiveSupabase &&
                JahanConfig.assistanceSubmitUrl == null
            NavHost(
                navController = authNavController,
                startDestination = RouteWelcome
            ) {
                composable<RouteWelcome> {
                    Box(Modifier.safeDrawingPadding()) {
                        WelcomePage({ authNavController.navigate(RouteLogin) }, { authNavController.navigate(RouteRegister) },
                            { authNavController.navigate(RouteGuestStore) }, com.example.R.drawable.jahan_orbit, "جهان نت")
                    }
                }
                composable<RouteGuestStore> { GuestStore(back={authNavController.popBackStack()}) { id -> pendingProduct=id; authNavController.navigate(RouteLogin) } }
                composable<RouteLogin> {
                    LoginScreen(
                        backendMode = state.backendMode,
                        privateManagerOnboarding = false,
                        isOnline = state.isOnline,
                        onGoogleSignIn = null,
                        isLoading = state.actionInProgress,
                        errorMessage = state.actionError,
                        infoMessage = state.actionMessage,
                        onLogin = { identifier, pass -> viewModel.login(identifier, pass) },
                        onQuickDemoLogin = { role -> viewModel.quickDemoLogin(role) },
                        onRecoverAccount = { identifier -> viewModel.recoverAccount(identifier) },
                        onRedeemAdminCode = { code, password -> viewModel.redeemAdminCode(code, password) },
                        onNavigateToRegister = {
                            viewModel.clearFeedback()
                            authNavController.navigate(RouteRegister)
                        },
                        onClearMessages = { viewModel.clearFeedback() }
                    )
                }
                composable<RouteRegister> {
                    CustomerApplication { authNavController.popBackStack() }
                }
            }
        }
        is AuthUiState.NeedsCurrencySelection -> {
            CurrencySelectionScreen(
                user = auth.user,
                isLoading = state.actionInProgress,
                errorMessage = state.actionError,
                onConfirmCurrency = { currency ->
                    viewModel.selectInitialCurrency(auth.user.id, currency)
                }
            )
        }
        is AuthUiState.Authenticated -> {
            if (auth.user.role == UserRole.ADMIN && state.backendMode == BackendMode.LiveSupabase) {
                val operator = remember(auth.user.id) { AccountAssistanceOperator(auth.user.id) }
                val session = remember(operator) { operator.observeVerifiedSession() }
                val verified by session.collectAsStateWithLifecycle(initialValue = false)
                if (verified && com.example.data.remote.JahanApi.managerSecondaryActive && auth.user.isActive) {
                    LaunchedEffect(auth.user.id, state.isOnline) {
                        if (state.isOnline) viewModel.refreshVerifiedAdminData(auth.user.id)
                    }
                    AuthenticatedNavShell(viewModel = viewModel, currentUser = auth.user)
                } else {
                    ManagerCodeScreen(
                        firstLogin = com.example.data.remote.JahanApi.currentUserOrNull()?.appMetadata?.get("owner_bootstrap")?.toString() == "true",
                        onExit = viewModel::logout
                    )
                }
            } else {
                AuthenticatedNavShell(viewModel = viewModel, currentUser = auth.user, pendingProduct=pendingProduct, consumed={pendingProduct=null})
            }
        }
    }
}

@Composable
private fun AuthenticatedNavShell(
    viewModel: ArianaViewModel,
    currentUser: com.example.domain.model.UserProfile, pendingProduct:String?=null, consumed:()->Unit={}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    LaunchedEffect(currentUser.id,pendingProduct){
        val draft=com.example.data.remote.JahanApi.pendingPurchase(currentUser.id)
        if(draft!=null) {navController.navigate(RouteCheckout(draft.product,draft.custom,draft.recipient)){launchSingleTop=true}; if(pendingProduct!=null) consumed()}
        else pendingProduct?.let{ navController.navigate(RouteCheckout(it)); consumed() }
    }
    LaunchedEffect(currentUser.id,state.userOrders,state.actionInProgress){
        val draft=com.example.data.remote.JahanApi.pendingPurchase(currentUser.id)
        val accepted=state.userOrders.firstOrNull{draft?.submitted==true && it.userId==currentUser.id && it.idempotencyKey==draft.key}
        if(accepted!=null && draft!=null && !state.actionInProgress){
            com.example.data.remote.JahanApi.finishPurchase(currentUser.id,draft.key)
            navController.navigate(RouteOrderConfirmation(accepted.id)){launchSingleTop=true}
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination

    fun switchBottomTab(tab: BottomNavTab) {
        val targetRoute: Any = when (tab) {
            BottomNavTab.HOME -> RouteHome
            BottomNavTab.SERVICES -> RouteServices
            BottomNavTab.WALLET -> RouteAddBalance
            BottomNavTab.TRANSACTIONS -> RouteTransactions
            BottomNavTab.NETWORK -> RouteNetwork
            BottomNavTab.ORDERS -> RouteOrders
            BottomNavTab.PROFILE -> RouteProfile
        }
        navController.navigate(targetRoute) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    CompositionLocalProvider(com.example.ui.components.LocalBusinessPages provides viewModel.businessPages.takeIf { state.backendMode==com.example.data.repository.BackendMode.LiveSupabase },
        LocalReferenceMenu provides { if(currentUser.role==UserRole.ADMIN) navController.navigate(RouteAdminDashboard){launchSingleTop=true} else navController.navigate(RouteMenu) },
        LocalCustomerHome provides { switchBottomTab(BottomNavTab.HOME) }) {
    Scaffold(
        containerColor = ArianaColors.Background,
        bottomBar = {
            if(currentUser.role!=UserRole.ADMIN) {
                val tab = when {
                    destination?.hasRoute<RouteHome>() == true -> 0
                    destination?.hasRoute<RouteServices>() == true -> 1
                    destination?.hasRoute<RouteOrders>() == true -> 2
                    destination?.hasRoute<RouteWallet>() == true -> 3
                    destination?.hasRoute<RouteMenu>() == true -> 4
                    else -> null
                }
                if(tab != null) { LiveRail(tab) { index ->
                    val route: Any = listOf(RouteHome, RouteServices, RouteOrders, RouteWallet, RouteMenu)[index]
                    navController.navigate(route) { launchSingleTop = true; popUpTo<RouteHome>() }
                } }
            }
            if(currentUser.role == UserRole.ADMIN){
                NavigationBar(containerColor=com.example.ui.theme.ArianaColors.Surface) {
                    listOf("خانه" to RouteAdminDashboard, "سفارش‌ها" to RouteAdminOrders(),"پرداخت‌ها" to RouteAdminDeposits,"مشتریان" to RouteAdminUsers,"بیشتر" to RouteAdminBroadcastSettings).forEachIndexed { index,(label,route) ->
                        NavigationBarItem(selected=destination?.route?.substringBefore("/")?.substringAfterLast(".")==route::class.simpleName,onClick={navController.navigate(route as Any){launchSingleTop=true;popUpTo<RouteAdminDashboard>()}},icon={Icon(listOf(Icons.Outlined.Home,Icons.Outlined.ReceiptLong,Icons.Outlined.AccountBalanceWallet,Icons.Outlined.People,Icons.Outlined.Settings)[index],null)},label={Text(label,maxLines=1)})
                    }
                }

            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding()))
        ) {
            NavHost(
                navController = navController,
                startDestination = if(currentUser.role==UserRole.ADMIN) RouteAdminDashboard else RouteHome
            ) {
                composable<RouteHawala> {
                    if(currentUser.role == UserRole.CUSTOMER) HawalaScreen(currentUser) { navController.popBackStack() }
                }
                composable<RouteAdminHawala> {
                    if(currentUser.role == UserRole.ADMIN) HawalaScreen(currentUser) { navController.popBackStack() }
                }
                composable<RouteHome> {
                    LiveHome(state, currentUser, { navController.navigate(it) })
                }

                composable<RouteReferenceCategory> { entry ->
                    ReferenceCategoryScreen(state, entry.toRoute<RouteReferenceCategory>().index,
                        { navController.popBackStack() }, { navController.navigate(RouteGameDetails(it)) },
                        { product, recipient -> navController.navigate(RouteCheckout(product.id, initialRecipient = recipient)) },
                        { productId, amount, recipient -> navController.navigate(RouteCheckout(productId, amount, recipient)) })
                }
                composable<RouteMenu> {
                    LiveMenu({ navController.popBackStack() }, { navController.navigate(it) },viewModel::logout)
                }
                composable<RouteIdentity> {
                    ReferenceFrame(Modifier.safeDrawingPadding()) {
                        IdentityPage(currentUser.email.ifBlank { currentUser.phone }, currentUser.fullName,
                            { navController.popBackStack() }, LocalCustomerHome.current)
                    }
                }
                composable<RouteFinance> {
                    ReferenceFinanceScreen(state,{ navController.popBackStack() },{ navController.navigate(RouteTransactions) })
                }
                composable<RouteNetwork> {
                    Column(Modifier.fillMaxSize().statusBarsPadding()) {
                        AppHeader(title = "شبکه", showBack = true, onBack = { navController.popBackStack() })
                        com.example.ui.components.EmptyState("موردی برای نمایش نیست", "")
                        TextButton(onClick = { navController.navigate(RouteProfile) }) { Text("حساب کاربری") }
                    }
                }
                composable<RouteServices> {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    LiveCategories(state, { navController.popBackStack() }, { navController.navigate(it) }, { scope.launch { viewModel.refreshForegroundData(true) } })
                }

                composable<RouteWallet> {
                    LiveWallet(state, currentUser, { navController.popBackStack() }, {
                        viewModel.clearFeedback()
                        navController.navigate(RouteAddBalance)
                    }, { navController.navigate(RouteTransactions) })
                }

                composable<RouteOrders> {
                    OrdersScreen(
                        state = state,
                        onOpenOrderDetails = { orderId ->
                            navController.navigate(RouteOrderDetails(orderId))
                        }
                    )
                }

                composable<RouteProfile> {
                    ProfileScreen(
                        state = state,
                        onOpenNotifications = { navController.navigate(RouteNotifications) },
                        onOpenSettings = { section ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteSettingsSupport(section))
                        },
                        onOpenAdminPanel = {
                            if (currentUser.role == UserRole.ADMIN) {
                                viewModel.clearFeedback()
                                navController.navigate(RouteAdminDashboard)
                            }
                        },
                        onToggleOfflineSim = { viewModel.setSimulatedOffline(it) },
                        onLogout = { viewModel.logout() }
                    )
                }

                composable<RouteGamesList> { entry ->
                    val route = entry.toRoute<RouteGamesList>()
                    GamesListScreen(
                        state = state,
                        initialCategorySlug = route.categorySlug,
                        onBack = { navController.popBackStack() },
                        onSelectGame = { game ->
                            when (game.id) {
                                "game_recharge" -> navController.navigate(RouteMobileRecharge)
                                "game_internet" -> navController.navigate(RouteInternetPackages)
                                else -> navController.navigate(RouteGameDetails(game.id))
                            }
                        }
                    )
                }

                composable<RouteGameDetails> { entry ->
                    val route = entry.toRoute<RouteGameDetails>()
                    GameDetailsScreen(
                        state = state,
                        gameId = route.gameId,
                        onBack = { navController.popBackStack() },
                        onToggleFavorite = { viewModel.toggleFavorite(route.gameId) },
                        onBuyPackage = { product ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(productId = product.id))
                        }
                    )
                }

                composable<RouteCheckout> { entry ->
                    val route = entry.toRoute<RouteCheckout>()
                    CheckoutScreen(
                        state = state,
                        productId = route.productId,
                        customAmountMinor = route.customAmountMinor,
                        initialRecipient = route.initialRecipient,
                        onCharge = { navController.navigate(RouteAddBalance) },
                        onBack = { navController.popBackStack() },
                        onConfirmOrder = { recipientId, notes, idempotencyKey, expectedCurrency, expectedPriceMinor ->
                            viewModel.placeOrder(
                                userId = currentUser.id,
                                productId = route.productId,
                                recipientId = recipientId,
                                notes = notes,
                                idempotencyKey = idempotencyKey,
                                expectedCurrency = expectedCurrency,
                                expectedPriceMinor = expectedPriceMinor,
                                customAmountMinor = route.customAmountMinor
                            ) { createdOrder ->
                                navController.navigate(RouteOrderConfirmation(createdOrder.id)) {
                                    popUpTo<RouteCheckout> { inclusive = true }
                                }
                            }
                        }
                    )
                }

                composable<RouteOrderConfirmation> { entry ->
                    val route = entry.toRoute<RouteOrderConfirmation>()
                    val orderFlow=remember(route.orderId) { viewModel.observeOrderDetail(route.orderId) }
                    val pair by orderFlow.collectAsStateWithLifecycle(initialValue = null to emptyList())
                    val order = pair.first ?: state.lastCreatedOrder?.takeIf { it.id == route.orderId }
                    OrderConfirmationScreen(
                        order = order,
                        onViewOrder = { id ->
                            navController.navigate(RouteOrderDetails(id)) {
                                popUpTo<RouteOrderConfirmation> { inclusive = true }
                            }
                        },
                        onBackToHome = {
                            navController.navigate(RouteHome) {
                                popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable<RouteOrderDetails> { entry ->
                    val route = entry.toRoute<RouteOrderDetails>()
                    val detailFlow=remember(route.orderId) { viewModel.observeOrderDetail(route.orderId) }
                    val pair by detailFlow.collectAsStateWithLifecycle(initialValue = null to emptyList())
                    OrderDetailsScreen(
                        state = state,
                        order = pair.first,
                        history = pair.second,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<RouteAddBalance> {
                    AddBalanceRequestScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSubmitRequest = { amountMinor, reference, notes, receiptUri, requestId, methodId, methodRevision ->
                            viewModel.submitDepositRequest(
                                userId = currentUser.id,
                                amountMinor = amountMinor,
                                paymentReference = reference,
                                notes = notes,
                                receiptUri = receiptUri,
                                requestId = requestId,
                                paymentMethodId = methodId,
                                methodRevision = methodRevision
                            ) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                composable<RouteTransactions> {
                    ReferenceFrame(Modifier.safeDrawingPadding()) {
                        HistoryPage(state, { navController.popBackStack() }, LocalCustomerHome.current)
                    }
                }

                composable<RouteMobileRecharge> {
                    MobileRechargeScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onProceedToCheckout = { productId, customAmountMinor, phone ->
                            viewModel.clearFeedback()
                            navController.navigate(
                                RouteCheckout(
                                    productId = productId,
                                    customAmountMinor = customAmountMinor,
                                    initialRecipient = phone.ifBlank { null }
                                )
                            )
                        }
                    )
                }

                composable<RouteInternetPackages> {
                    InternetPackagesScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onBuyPackage = { product ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(productId = product.id))
                        },
                        onBuyWithRecipient = { product, recipient ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(productId = product.id, initialRecipient = recipient))
                        },
                        onRecharge = { product, amount, recipient ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(product,amount,recipient.ifBlank { null }))
                        }
                    )
                }

                composable<RouteSearch> {
                    SearchScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onOpenGameDetails = { gameId -> navController.navigate(RouteGameDetails(gameId)) },
                        onOpenInternetPackages = { navController.navigate(RouteInternetPackages) },
                        onOpenMobileRecharge = { navController.navigate(RouteMobileRecharge) },
                        onOpenCheckout = { prodId ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(productId = prodId))
                        }
                    )
                }

                composable<RouteNotifications> {
                    NotificationsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onMarkRead = { id -> viewModel.markNotificationRead(id) },
                        onMarkAllRead = { viewModel.markAllNotificationsRead(currentUser.id) }
                    )
                }

                composable<RouteSettingsSupport> { entry ->
                    val route = entry.toRoute<RouteSettingsSupport>()
                    SettingsAndSupportScreen(
                        state = state,
                        initialSection = route.section,
                        onBack = { navController.popBackStack() },
                        onUpdateProfile = { name, phone -> viewModel.updateProfile(currentUser.id, name, phone) },
                        onChangePassword = { curr, newP -> viewModel.changePassword(currentUser.id, curr, newP) },
                        onSelectLanguage = { lang -> viewModel.setLanguage(lang) },
                        onToggleNotifications = { enabled -> viewModel.setNotificationsEnabled(enabled) }
                    )
                }

                // --- Admin Module (Strict Role Check on every route) ---
                composable<RouteAdminDashboard> {
                    AdminDashboardScreen(
                        state = state,
                        onLogout=viewModel::logout,
                        onBack = { navController.popBackStack() },
                        onOpenOrders = { filter ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminOrders(filter))
                        },
                        onOpenUsers = {
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminUsers)
                        },
                        onOpenDeposits = {
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminDeposits)
                        },
                        onOpenCatalog = {
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminCatalog)
                        },
                        onOpenReports = {
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminReports)
                        },
                        onOpenBroadcastAndSettings = {
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminBroadcastSettings)
                        },
                        onOpenHawala = { navController.navigate(RouteAdminHawala) },
                        onOpenPaymentMethods = {
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminPaymentMethods)
                        }
                    )
                }

                composable<RouteAdminPaymentMethods> {
                    AdminPaymentMethodsScreen(state = state, onBack = { navController.popBackStack() })
                }

                composable<RouteAdminOrders> { entry ->
                    val route = entry.toRoute<RouteAdminOrders>()
                    AdminOrdersScreen(
                        state = state,
                        initialFilter = route.initialFilter,
                        onBack = { navController.popBackStack() },
                        onOpenOrderDetail = { orderId ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminOrderDetail(orderId))
                        }
                    )
                }

                composable<RouteAdminOrderDetail> { entry ->
                    val route = entry.toRoute<RouteAdminOrderDetail>()
                    val detailFlow=remember(route.orderId) { viewModel.observeOrderDetail(route.orderId) }
                    val pair by detailFlow.collectAsStateWithLifecycle(initialValue = null to emptyList())
                    val order = pair.first
                    AdminOrderDetailScreen(
                        state = state,
                        order = order,
                        onBack = { navController.popBackStack() },
                        onUpdateStatus = { newStatus, note ->
                            viewModel.adminUpdateOrderStatus(currentUser.id, route.orderId, newStatus, note)
                        }
                    )
                }

                composable<RouteAdminDeposits> {
                    AdminDepositsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onLoadReceipt = { request -> viewModel.adminDownloadReceipt(currentUser.id, request) },
                        onReviewDeposit = { depId, approve, note ->
                            viewModel.adminReviewDeposit(currentUser.id, depId, approve, note)
                        }
                    )
                }

                composable<RouteAdminUsers> {
                    AdminUsersScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onOpenUserDetail = { uid ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteAdminUserDetail(uid))
                        }
                    )
                }

                composable<RouteAdminUserDetail> { entry ->
                    val route = entry.toRoute<RouteAdminUserDetail>()
                    AdminUserDetailScreen(
                        state = state,
                        targetUserId = route.userId,
                        onBack = { navController.popBackStack() },
                        onManualAdjustBalance = { amountMinor, isCredit, ref, notes, expectedCurrency, idempotencyKey, onSuccess ->
                            viewModel.adminManualBalanceAdjustment(
                                adminId = currentUser.id,
                                targetUserId = route.userId,
                                amountMinor = amountMinor,
                                isCredit = isCredit,
                                paymentReference = ref,
                                notes = notes,
                                expectedCurrency = expectedCurrency,
                                idempotencyKey = idempotencyKey,
                                onSuccess = onSuccess
                            )
                        },
                        onToggleActive = { active ->
                            viewModel.adminToggleUserActive(currentUser.id, route.userId, active)
                        }
                    )
                }

                composable<RouteAdminCatalog> {
                    AdminCatalogScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSaveProduct = { prod -> viewModel.adminSaveProduct(currentUser.id, prod) },
                        onSaveGame = { game -> viewModel.adminSaveGame(currentUser.id, game) },
                        onSaveProvider = { prov -> viewModel.adminSaveProvider(currentUser.id, prov) },
                        onSaveCategory = { cat -> viewModel.adminSaveCategory(currentUser.id, cat) },
                        onSaveBanner = { ban -> viewModel.adminSaveBanner(currentUser.id, ban) },
                        onDeleteBanner = { id -> viewModel.adminDeleteBanner(currentUser.id, id) }
                    )
                }

                composable<RouteAdminReports> {
                    AdminReportsScreen(
                        state = state,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<RouteAdminBroadcastSettings> {
                    AdminBroadcastAndSettingsScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onSendBroadcast = { title, body ->
                            viewModel.adminSendBroadcast(currentUser.id, null, title, body)
                        },
                        onSaveSettings = { settings ->
                            viewModel.adminUpdateSettings(currentUser.id, settings)
                        }
                    )
                }
            }
        }
    }
    }
}
