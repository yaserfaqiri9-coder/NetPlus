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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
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
import com.example.domain.model.Currency
import com.example.domain.model.UserRole
import com.example.ui.ArianaViewModel
import com.example.ui.AuthUiState
import com.example.ui.screens.*
import com.example.ui.theme.ArianaColors
import kotlinx.serialization.Serializable

// --- Type-Safe Navigation Routes ---

@Serializable data object RouteWelcome
@Serializable data object RouteIdentity
@Serializable data object RouteGuestStore
@Serializable data object RouteLogin
@Serializable data object RouteRegister

@Serializable data object RouteDomesticRecharge
@Serializable data object RouteActions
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
    val initialRecipient: String? = null,
    val networkCode: String? = null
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
@Serializable data object RouteNotifications
@Serializable data class RouteSettingsSupport(val section: String = "account")

// --- Admin Routes ---
@Serializable data object RouteAdminDashboard
@Serializable data object RouteAdminUsers
@Serializable data object RouteAdminFinance
@Serializable data object RouteAdminMore
@Serializable data class RouteAdminTreasury(val currency: String)
@Serializable data object RouteAdminServices
@Serializable data object RouteAdminCredit
@Serializable data object RouteAdminRegistrations
@Serializable data object RouteAdminNotifications
@Serializable data class RouteAdminUserDetail(val userId: String, val startCredit: Boolean = false)
@Serializable data object RouteAdminDeposits
@Serializable data class RouteAdminOrders(val initialFilter: String = "ALL")
@Serializable data class RouteAdminOrderDetail(val orderId: String)
@Serializable data class RouteAdminCatalog(val tab: Int = 0)
@Serializable data class RouteAdminReports(val tab: Int = 0)
@Serializable data class RouteAdminBroadcastSettings(val section: String = "settings")
@Serializable data object RouteHawala
@Serializable data object RouteAdminHawala
@Serializable data object RouteAdminPaymentMethods

@Composable
fun ArianaAppRoot(viewModel: ArianaViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val api=com.example.data.remote.JahanApi
    val waiting by api.awaitingApproval.collectAsStateWithLifecycle()
    val announcement by viewModel.approvalNotice.collectAsStateWithLifecycle()
    announcement?.let { message ->
        AlertDialog(onDismissRequest={viewModel.approvalNotice.value=null},
            text={Text(message)},confirmButton={TextButton(onClick={viewModel.approvalNotice.value=null}){Text("باشه")}})
    }
    var pendingProduct by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    when (val auth = state.authState) {
        AuthUiState.Loading -> {
            SplashScreen()
        }
        AuthUiState.Unauthenticated -> {
            val authNavController = rememberNavController()
            val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
            LaunchedEffect(waiting,lifecycle) {
                if(waiting) {
                    pendingProduct=null
                    authNavController.navigate(RouteGuestStore){ launchSingleTop=true; popUpTo<RouteWelcome>() }
                    lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                        while(true) {
                            viewModel.checkRegistrationApproval()
                            kotlinx.coroutines.delay(20000)
                        }
                    }
                }
            }
            val privateManagerOnboarding = state.backendMode == BackendMode.LiveSupabase &&
                JahanConfig.assistanceSubmitUrl == null
            NavHost(
                navController = authNavController,
                startDestination = RouteWelcome
            ) {
                composable<RouteWelcome> {
                    Box(Modifier.safeDrawingPadding()) {
                        WelcomePage({ authNavController.navigate(RouteLogin) }, { authNavController.navigate(RouteRegister) },
                            { authNavController.navigate(RouteGuestStore) }, com.example.R.drawable.jahan_orbit, androidx.compose.ui.res.stringResource(com.example.R.string.app_name))
                    }
                }
                composable<RouteGuestStore> { GuestStore(back={authNavController.popBackStack()},waiting=waiting,
                    register={authNavController.navigate(RouteRegister)},checkNow=viewModel::checkRegistrationApproval) { id ->
                    if(!waiting){ pendingProduct=id; authNavController.navigate(RouteLogin) }
                } }
                composable<RouteLogin> {
                    LoginScreen(
                        onBack = { viewModel.clearFeedback(); authNavController.popBackStack() },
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
    val alert by com.example.OrderAlerts.destination.collectAsState()
    val alertContext=androidx.compose.ui.platform.LocalContext.current
    val askPrefs=remember { alertContext.getSharedPreferences("alert_permission",android.content.Context.MODE_PRIVATE) }
    var explain by remember { mutableStateOf(false) }
    var grantEpoch by remember { mutableIntStateOf(0) }
    val permission=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()){ grantEpoch++ }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { grantEpoch++ }
    LaunchedEffect(currentUser.id,state.localPrefs.notificationsEnabled,grantEpoch){
        if(currentUser.role==UserRole.CUSTOMER){
            com.example.OrderAlerts.channel(alertContext)
            if(state.localPrefs.notificationsEnabled && android.os.Build.VERSION.SDK_INT>=33 &&
                !com.example.OrderAlerts.allowed(alertContext) && !askPrefs.getBoolean("asked",false)) explain=true
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.example.OrderAlerts.configure(alertContext,state.localPrefs.notificationsEnabled) }
            }
        }
    }
    if (explain) {
        fun close() { explain=false;askPrefs.edit().putBoolean("asked",true).apply() }
        AlertDialog(onDismissRequest={close()},title={Text("اعلان‌های جهان نت")},
            text={Text("برای شنیدن صدای پیام‌ها و تغییر وضعیت سفارش‌ها، اجازهٔ اعلان را فعال کنید. جزئیات حساب روی صفحهٔ قفل نمایش داده نمی‌شود.")},
            confirmButton={ TextButton(onClick={close();if(android.os.Build.VERSION.SDK_INT>=33)permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)}) { Text("ادامه") } },
            dismissButton={ TextButton(onClick={close()}) { Text("فعلاً نه") } })
    }
    LaunchedEffect(alert,currentUser.id){
        val request=alert?:return@LaunchedEffect
        if(request.first==currentUser.id){
            val owned=request.second.isNotEmpty() && runCatching{
                com.example.data.remote.JahanApi.select("orders",mapOf("id" to request.second,"user_id" to currentUser.id),order="id.asc",limit=1)
                    .decodeList<com.example.data.remote.SupabaseOrderDto>().singleOrNull()?.userId==currentUser.id
            }.getOrDefault(false)
            if(owned)navController.navigate(RouteOrderDetails(request.second)){launchSingleTop=true}
            else navController.navigate(RouteNotifications){launchSingleTop=true}
        }
        com.example.OrderAlerts.destination.value=null
    }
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

    val customerTabs = remember { listOf<Any>(RouteHome, RouteActions, RouteMenu, RouteOrders, RouteServices) }
    var menuOpen by remember(currentUser.id) { mutableStateOf(false) }
    val customerMessages = remember(currentUser.id) { SnackbarHostState() }
    val messageScope = rememberCoroutineScope()
    fun openCustomer(route: Any) {
        if (currentUser.role != UserRole.CUSTOMER) return
        if (route == RouteMenu) { menuOpen = true; return }
        viewModel.clearFeedback()
        navController.navigate(route) {
            launchSingleTop = true
            if (route in customerTabs) {
                // Do not restore a nested checkout or operation when reselecting a tab.
                popUpTo<RouteHome> {
                    saveState = destination?.hasRoute<RouteActions>() == true ||
                        destination?.hasRoute<RouteOrders>() == true || destination?.hasRoute<RouteServices>() == true
                }
                restoreState = route != RouteHome
            }
        }
    }

    if (currentUser.role == UserRole.CUSTOMER && currentUser.isActive) {
        com.example.ui.screens.CustomerDecisionAlert(currentUser.id, state.notifications,
            state.localPrefs.notificationsEnabled) {
            if (destination?.hasRoute<RouteNotifications>() != true) openCustomer(RouteNotifications)
        }
    }

    CompositionLocalProvider(com.example.ui.components.LocalBusinessPages provides viewModel.businessPages.takeIf { state.backendMode==com.example.data.repository.BackendMode.LiveSupabase },
        LocalReferenceMenu provides { if(currentUser.role==UserRole.ADMIN) navController.navigate(RouteAdminDashboard){launchSingleTop=true} else menuOpen = true },
        LocalCustomerBack provides { navController.popBackStack() },
        LocalCustomerHome provides { openCustomer(RouteHome) }) {
    Box(Modifier.fillMaxSize()) {
    val imeOpen=WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)>0
    Scaffold(
        containerColor = ArianaColors.Background,
        snackbarHost = { if (currentUser.role == UserRole.CUSTOMER) SnackbarHost(customerMessages) },
        bottomBar = {
            if(!imeOpen) {
            if(currentUser.role!=UserRole.ADMIN) {
                val tab = when {
                    destination?.hasRoute<RouteHome>() == true -> 0
                    destination?.hasRoute<RouteActions>() == true -> 1
                    destination?.hasRoute<RouteOrders>() == true -> 3
                    destination?.hasRoute<RouteServices>() == true -> 4
                    else -> -1
                }
                LiveRail(tab) { index ->
                    if (index == 2) menuOpen = true else if (index != tab) openCustomer(customerTabs[index])
                }
            }
            if(currentUser.role == UserRole.ADMIN){
                val selected = when {
                    destination?.hasRoute<RouteAdminOrders>() == true || destination?.hasRoute<RouteAdminOrderDetail>() == true -> 1
                    destination?.hasRoute<RouteAdminUsers>() == true || destination?.hasRoute<RouteAdminUserDetail>() == true ||
                        destination?.hasRoute<RouteAdminRegistrations>() == true -> 3
                    destination?.hasRoute<RouteAdminMore>() == true || destination?.hasRoute<RouteAdminServices>() == true ||
                        destination?.hasRoute<RouteAdminCatalog>() == true || destination?.hasRoute<RouteAdminBroadcastSettings>() == true -> 4
                    destination?.hasRoute<RouteAdminDashboard>() == true || destination?.hasRoute<RouteAdminNotifications>() == true -> 0
                    else -> 2
                }
                AdminBottomNavigation(selected) { index ->
                    val route: Any = listOf(RouteAdminDashboard, RouteAdminOrders(), RouteAdminFinance, RouteAdminUsers, RouteAdminMore)[index]
                    viewModel.clearFeedback()
                    navController.navigate(route) { launchSingleTop = true; popUpTo<RouteAdminDashboard>() }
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
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        ) {
            NavHost(
                navController = navController,
                startDestination = if(currentUser.role==UserRole.ADMIN) RouteAdminDashboard else RouteHome
            ) {
                composable<RouteActions> {
                    CustomerActions({ navController.popBackStack() }, ::openCustomer)
                }
                composable<RouteDomesticRecharge> {
                    MobileRechargeScreen(state, { navController.popBackStack() }, { product, amount, phone, network ->
                        viewModel.clearFeedback()
                        navController.navigate(RouteCheckout(product, amount, phone.ifBlank { null }, network))
                    })
                }
                composable<RouteHawala> {
                    if(currentUser.role == UserRole.CUSTOMER) HawalaScreen(currentUser) { navController.popBackStack() }
                }
                composable<RouteAdminHawala> {
                    if(currentUser.role == UserRole.ADMIN) HawalaScreen(currentUser) { navController.popBackStack() }
                }
                composable<RouteHome> {
                    LiveHome(state, currentUser, ::openCustomer)
                }

                composable<RouteReferenceCategory> { entry ->
                    ReferenceCategoryScreen(state, entry.toRoute<RouteReferenceCategory>().index,
                        { navController.popBackStack() }, { navController.navigate(RouteGameDetails(it)) },
                        { product, recipient -> navController.navigate(RouteCheckout(product.id, initialRecipient = recipient)) },
                        { productId, amount, recipient, network -> navController.navigate(RouteCheckout(productId, amount, recipient, network)) })
                }
                composable<RouteMenu> {
                    LiveMenu({ navController.popBackStack() }, ::openCustomer,viewModel::logout)
                }
                composable<RouteIdentity> {
                    ReferenceFrame(Modifier.safeDrawingPadding()) {
                        IdentityPage(currentUser.email.ifBlank { currentUser.phone }, currentUser.fullName,
                            { navController.popBackStack() }, LocalCustomerHome.current)
                    }
                }
                composable<RouteFinance> {
                    ReferenceFinanceScreen(state,{ navController.popBackStack() },{ navController.navigate(RouteTransactions) }, { openCustomer(RouteAddBalance) })
                }
                composable<RouteServices> {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    LiveCategories(state, { navController.popBackStack() }, ::openCustomer, { scope.launch { viewModel.refreshForegroundData(true) } })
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
                        onBack = { navController.popBackStack() },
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
                    val service=com.example.ui.components.rememberCatalogWindow(state,"games",mapOf("id" to route.gameId)).rows.firstOrNull{it.game?.id==route.gameId}?.game
                    if(service?.packageMarket() in listOf("voice","sms")){
                        ServiceMarket(state,checkNotNull(service).packageMarket(),{navController.popBackStack()},
                            {product,phone->viewModel.clearFeedback();navController.navigate(RouteCheckout(product.id,initialRecipient=phone.ifBlank{null}))},
                            {viewModel.toggleFavorite(it)},legacyId=service.id.takeIf{service.marketKind.isBlank()}){reset->
                                GameDetailsScreen(state,service.id,reset,{viewModel.toggleFavorite(service.id)},{navController.navigate(RouteCheckout(it.id))})
                            }
                    } else GameDetailsScreen(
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
                        initialRecipient = route.initialRecipient, initialNetwork = route.networkCode,
                        onCharge = { openCustomer(RouteAddBalance) },
                        onBack = { navController.popBackStack() },
                        onConfirmOrder = { _,_,_,_,_ -> error("Purchase verification required") },
                        secureConfirm = { recipientId, notes, idempotencyKey, expectedCurrency, expectedPriceMinor, pin, finalCustomer ->
                            viewModel.placeOrder(
                                userId = currentUser.id,
                                productId = route.productId,
                                recipientId = recipientId,
                                notes = notes,
                                idempotencyKey = idempotencyKey,
                                expectedCurrency = expectedCurrency,
                                expectedPriceMinor = expectedPriceMinor, purchasePin = pin, finalCustomer = finalCustomer,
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

                composable<RouteAddBalance> { depositEntry ->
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
                                // A delayed response must not pop a different screen.
                                if (navController.currentBackStackEntry === depositEntry) {
                                    navController.popBackStack()
                                }
                                messageScope.launch {
                                    customerMessages.showSnackbar("درخواست شارژ ثبت شد و در انتظار بررسی است.")
                                }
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
                    ServiceMarket(state,"recharge",{navController.popBackStack()},
                        {product,phone->viewModel.clearFeedback();navController.navigate(RouteCheckout(product.id,initialRecipient=phone.ifBlank{null}))},
                        {viewModel.toggleFavorite(it)}) { leave ->
                    MobileRechargeScreen(
                        state = state,
                        onBack = leave,
                        onProceedToCheckout = { productId, customAmountMinor, phone, network ->
                            viewModel.clearFeedback()
                            navController.navigate(
                                RouteCheckout(
                                    productId = productId,
                                    customAmountMinor = customAmountMinor,
                                    initialRecipient = phone.ifBlank { null }, networkCode = network
                                )
                            )
                        }
                    )
                    }
                }

                composable<RouteInternetPackages> {
                    ServiceMarket(state,"internet",{navController.popBackStack()},
                        {product,phone->viewModel.clearFeedback();navController.navigate(RouteCheckout(product.id,initialRecipient=phone.ifBlank{null}))},
                        {viewModel.toggleFavorite(it)}) { leave ->
                    InternetPackagesScreen(
                        state = state,
                        onBack = leave,
                        onBuyPackage = { product ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(productId = product.id))
                        },
                        onBuyWithRecipient = { product, recipient ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(productId = product.id, initialRecipient = recipient))
                        },
                        onRecharge = { product, amount, recipient, network ->
                            viewModel.clearFeedback()
                            navController.navigate(RouteCheckout(product,amount,recipient.ifBlank { null },network))
                        }
                    )
                    }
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
                if (currentUser.role == UserRole.ADMIN) {
                    val back: () -> Unit = { navController.popBackStack() }
                    fun openAdmin(route: Any) {
                        viewModel.clearFeedback()
                        navController.navigate(route) { launchSingleTop = true }
                    }
                    composable<RouteAdminDashboard> {
                        AdminDashboardScreen(
                            state = state,
                            onBack = back,
                            onOpenOrders = { openAdmin(RouteAdminOrders(it)) },
                            onOpenUsers = { openAdmin(RouteAdminUsers) },
                            onOpenDeposits = { openAdmin(RouteAdminDeposits) },
                            onOpenCatalog = { openAdmin(RouteAdminCatalog()) },
                            onOpenReports = { openAdmin(RouteAdminReports()) },
                            onOpenBroadcastAndSettings = { openAdmin(RouteAdminMore) },
                            onOpenHawala = { openAdmin(RouteAdminHawala) },
                            onOpenPaymentMethods = { openAdmin(RouteAdminPaymentMethods) },
                            onRegistrations = { openAdmin(RouteAdminRegistrations) },
                            onCredit = { openAdmin(RouteAdminCredit) },
                            onNotifications = { openAdmin(RouteAdminNotifications) },
                            onActivity = { openAdmin(RouteAdminReports(2)) }
                        )
                    }
                    composable<RouteAdminNotifications> {
                        AdminPage("اعلان‌ها", back) {
                            AdminWorkQueue(currentUser.id.takeIf { state.isOnline && state.backendMode == BackendMode.LiveSupabase && currentUser.isActive },
                                { openAdmin(RouteAdminOrders("OPEN")) }, { openAdmin(RouteAdminDeposits) },
                                { openAdmin(RouteAdminRegistrations) })
                        }
                    }
                    composable<RouteAdminRegistrations> {
                        AdminPage("درخواست‌های عضویت", back) {
                            if (currentUser.isActive && state.isOnline && state.backendMode == BackendMode.LiveSupabase) {
                                AdminPanelGroup { RegistrationReview() }
                            } else Text("برای بررسی درخواست‌ها به سرور وصل شوید.")
                        }
                    }
                    composable<RouteAdminFinance> {
                        AdminFinanceHub(currentUser.id.takeIf { currentUser.isActive && state.isOnline && state.backendMode == BackendMode.LiveSupabase }, back, { openAdmin(RouteAdminTreasury(it.code)) }, { openAdmin(RouteAdminDeposits) },
                            { openAdmin(RouteAdminCredit) }, { openAdmin(RouteAdminHawala) },
                            { openAdmin(RouteAdminPaymentMethods) }, { openAdmin(RouteAdminReports(1)) },
                            { openAdmin(RouteAdminReports()) })
                    }
                    composable<RouteAdminTreasury> { entry ->
                        TreasuryPanel(initialCurrency = Currency.fromCode(entry.toRoute<RouteAdminTreasury>().currency), onBack = back)
                    }
                    composable<RouteAdminMore> {
                        AdminMoreHub(back, { openAdmin(RouteAdminServices) },
                            { openAdmin(RouteAdminBroadcastSettings(it)) }, viewModel::logout)
                    }
                    composable<RouteAdminServices> { AdminServicesHub(back) { openAdmin(RouteAdminCatalog(it)) } }
                    composable<RouteAdminCredit> {
                        AdminUsersScreen(state, back, { openAdmin(RouteAdminUserDetail(it, true)) }, choosingForCredit = true)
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
                            onCustomer = { openAdmin(RouteAdminUserDetail(it)) },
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
                            onRegistrations = { openAdmin(RouteAdminRegistrations) },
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
                            startCredit = route.startCredit,
                            onOrder = { openAdmin(RouteAdminOrderDetail(it)) },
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

                    composable<RouteAdminCatalog> { entry ->
                        AdminCatalogScreen(
                            initialTab = entry.toRoute<RouteAdminCatalog>().tab,
                            state = state,
                            onBack = { navController.popBackStack() },
                            onArchiveCatalog = { table, id, archived -> viewModel.adminArchiveCatalog(currentUser.id, table, id, archived) },
                            onSaveProduct = { prod -> viewModel.adminSaveProduct(currentUser.id, prod) },
                            onSaveGame = { game -> viewModel.adminSaveGame(currentUser.id, game) },
                            onSaveProvider = { prov -> viewModel.adminSaveProvider(currentUser.id, prov) },
                            onSaveCategory = { cat -> viewModel.adminSaveCategory(currentUser.id, cat) },
                            onSaveBanner = { ban -> viewModel.adminSaveBanner(currentUser.id, ban) },
                            onDeleteBanner = { id -> viewModel.adminDeleteBanner(currentUser.id, id) }
                        )
                    }

                    composable<RouteAdminReports> { entry ->
                        AdminReportsScreen(
                            initialTab = entry.toRoute<RouteAdminReports>().tab,
                            state = state,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<RouteAdminBroadcastSettings> { entry ->
                        AdminBroadcastAndSettingsScreen(
                            section = entry.toRoute<RouteAdminBroadcastSettings>().section,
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
    if (menuOpen && currentUser.role == UserRole.CUSTOMER)
        CustomerSheet({ menuOpen = false }, ::openCustomer, viewModel::logout)
    }
    }
}
