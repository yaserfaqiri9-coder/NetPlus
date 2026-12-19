package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry

/** Synthetic UI-only fixtures. Never instantiate a repository or connect to Supabase. */
@RunWith(AndroidJUnit4::class)
class ReferenceDeviceVisualTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val now = 1_796_812_200_000L
    private val user = UserProfile("visual-fixture", "کاربر آزمایشی", "", "", UserRole.CUSTOMER, Currency.AFN, true, createdAtEpochMs = now)
    private val pubg = GameService("game_pubg", "games", "PUBG Mobile", "", "", "pubg", "", ServiceType.GAME_TOPUP, true, true, true)
    private val internet = pubg.copy(id = "game_internet", name = "بسته انترنت", imageKey = "internet", serviceType = ServiceType.INTERNET_PACKAGE)
    private val recharge = pubg.copy(id = "game_recharge", name = "شارژ موبایل", imageKey = "recharge", serviceType = ServiceType.MOBILE_RECHARGE, requiresPlayerId = false)
    private val products = listOf(60L to 63L,300L to 285L,600L to 560L,1800L to 1499L,3850L to 2999L,8100L to 5999L).mapIndexed { i,(amount,price) ->
        ProductPackage("visual_$i",pubg.id,null,"$amount UC","","PACKAGES","$amount UC",null,"مشخصات آزمایشی",price,0,0,true,i,catalogVisible=true)
    }
    private val state = ArianaAppUiState(authState = AuthUiState.Authenticated(user),
        wallet = Wallet("visual-wallet",user.id,Currency.AFN,12500,now),
        categories = listOf(ServiceCategory("games","games","بازی‌ها",CategoryType.GAMES,0,true)),
        games = listOf(pubg,pubg.copy(id="game_freefire",name="Free Fire",imageKey="freefire"),pubg.copy(id="game_cod",name="Call of Duty",imageKey="cod"),internet,recharge),
        products = products, providers = listOf("AWCC","ROSHAN","ETISALAT","ATOMA","SALAAM").mapIndexed { i,code -> TelecomProvider("visual-provider-$i",code,code,code,0xFF087AF0,true) },
        banners = listOf(Banner("visual-banner","خرید سریع UC پابجی","خدمات دیجیتالی و اعتبار بازی","","pubg",pubg.id,0,true)),
        userOrders = listOf(Order("visual-order","NP125436",user.id,products[0].id,"خرید UC پابجی","60 UC",ServiceType.GAME_TOPUP,"fixture","",Currency.AFN,63,OrderStatus.COMPLETED,null,"visual-key","pubg",now,now)),
        userLedger = listOf(LedgerTransaction("visual-tx",user.id,"visual-wallet",LedgerType.MANUAL_DEPOSIT,5000,true,Currency.AFN,7500,12500,"visual-reference","آزمایشی",null,"visual-tx-key",now)))

    @Test fun captureCustomerScreensAndVerifyPurchaseAndCountryControls() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            compose.activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT))
        }
        var screen by mutableStateOf("home")
        var disabled by mutableStateOf(false)
        var confirmations = 0
        val admin = state.copy(authState = AuthUiState.Authenticated(user.copy(role = UserRole.ADMIN)), allUsers = listOf(user), allWallets = listOfNotNull(state.wallet), allOrders = state.userOrders)
        var hostView: View? = null
        compose.setContent {
            hostView = LocalView.current
            ArianaTheme {
                Scaffold(containerColor = ArianaColors.Background, bottomBar = {
                    val tab = listOf("home","services","orders","wallet","menu").indexOf(if(screen=="offline") "home" else screen)
                    if (tab >= 0) LiveRail(tab) {}
                    else if(screen.startsWith("admin-")) AdminBottomNavigation(when(screen) {
                        "admin-dashboard" -> 0
                        "admin-orders", "admin-order-detail" -> 1
                        "admin-users", "admin-user-detail" -> 3
                        "admin-catalog", "admin-settings" -> 4
                        else -> 2
                    }) {}
                }) { padding ->
                    Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()).consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding()))) {
                        when(screen) {
                            "services" -> LiveCategories(state,{},{},{})
                            "welcome" -> WelcomePage({},{},{},com.example.R.drawable.jahan_orbit,androidx.compose.ui.res.stringResource(com.example.R.string.app_name))
                            "identity" -> ReferenceFrame { IdentityPage("","کاربر آزمایشی",{}, {}) }
                            "about" -> SettingsAndSupportScreen(state,"about",{}, { _,_ -> },{ _,_ -> },{}, {})
                            "language" -> SettingsAndSupportScreen(state,"language",{}, { _,_ -> },{ _,_ -> },{}, {})
                            "home" -> LiveHome(state,user,{})
                            "countries" -> InternetPackagesScreen(state, {}, {})
                            "direct" -> MobileRechargeScreen(state, {}, { _,_,_,_ -> })
                            "uc" -> GameDetailsScreen(if(disabled) state.copy(products = products.map { it.copy(isActive = false, catalogVisible = true) }) else state, pubg.id, {}, {}, {})
                            "orders" -> OrdersScreen(state, {})
                            "wallet" -> LiveWallet(state,user,{},{},{})
                            "deposit" -> AddBalanceRequestScreen(state, {}, { _,_,_,_,_,_,_ -> })
                            "transactions" -> ReferenceFrame { HistoryPage(state,{}, {}) }
                            "products" -> GamesListScreen(state,"games",{}, {})
                            "search" -> SearchScreen(state,{}, {}, {}, {}, {})
                            "profile" -> ProfileScreen(state,{}, {}, {}, {}, {}, onBack = {})
                            "notifications" -> NotificationsScreen(state,{}, {}, {})
                            "checkout" -> CheckoutScreen(state,products[0].id,null,null,{}, { _,_,_,_,_ -> confirmations++ })
                            "dialog" -> ConfirmationDialog("تأیید سفارش","جزئیات سفارش آزمایشی",onConfirm = {},onDismiss = {})
                            "error" -> ErrorState("ارتباط برقرار نشد.")
                            "loading" -> LoadingState()
                            "offline" -> LiveHome(state.copy(isOnline = false),user,{})
                            "login" -> LoginScreen(backendMode = state.backendMode, isOnline = true, isLoading = false,
                                errorMessage = null, infoMessage = null, onLogin = { _,_ -> }, onQuickDemoLogin = {},
                                onRecoverAccount = {}, onNavigateToRegister = {}, onClearMessages = {}, onBack = {})
                            "register" -> CustomerApplication {}
                            "currency" -> CurrencySelectionScreen(user,false,null,{})
                            "settings" -> SettingsAndSupportScreen(state,"account",{}, { _,_ -> },{ _,_ -> },{}, {})
                            "support" -> SettingsAndSupportScreen(state,"support",{}, { _,_ -> },{ _,_ -> },{}, {})
                            "security" -> SettingsAndSupportScreen(state,"security",{}, { _,_ -> },{ _,_ -> },{}, {})
                            "order-details" -> OrderDetailsScreen(state,state.userOrders.first(),emptyList(),{})
                            "order-confirmation" -> OrderConfirmationScreen(state.userOrders.first(),{}, {})
                            "admin-dashboard" -> AdminDashboardScreen(admin,{}, {}, {}, {}, {}, {}, {}, {})
                            "admin-users" -> AdminUsersScreen(admin,{}, {})
                            "admin-user-detail" -> AdminUserDetailScreen(admin,user.id,{}, { _,_,_,_,_,_,_ -> },{})
                            "admin-orders" -> AdminOrdersScreen(admin,"ALL",{}, {})
                            "admin-order-detail" -> AdminOrderDetailScreen(admin,state.userOrders.first(),{}, { _,_ -> })
                            "admin-deposits" -> AdminDepositsScreen(admin,{}, { Result.failure(IllegalStateException("Fixture has no receipt")) }, { _,_,_ -> })
                            "admin-catalog" -> AdminCatalogScreen(admin,{}, {}, {}, {}, {}, {}, {})
                            "admin-reports" -> AdminReportsScreen(admin,{})
                            "admin-settings" -> AdminBroadcastAndSettingsScreen(admin,{}, { _,_ -> },{})
                            "admin-payments" -> AdminPaymentMethodsScreen(admin,{})
                            "menu" -> LiveMenu({}, {}, {})
                            "finance" -> ReferenceFinanceScreen(state,{}, {})
                        }
                    }
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val width = context.resources.displayMetrics.widthPixels
        val directory = File(context.getExternalFilesDir(null), "reference-visual/$width").apply { mkdirs() }
        fun capture(name: String) {
            compose.waitForIdle()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            android.os.SystemClock.sleep(250)
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(directory,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            println("Captured $name ${bitmap.width}x${bitmap.height}")
        }
        val requested = InstrumentationRegistry.getArguments().getString("visual.only").orEmpty().split(",").filter { it.isNotBlank() }
        listOf("home","services","welcome","identity","about","language","countries","direct","uc","orders","wallet","deposit","transactions","products","search","profile","notifications","checkout","dialog","error","loading","offline","menu","finance",
            "login","register","currency","settings","support","security","order-details","order-confirmation","admin-dashboard","admin-users","admin-user-detail","admin-orders","admin-order-detail","admin-deposits","admin-catalog","admin-reports","admin-settings","admin-payments").filter { requested.isEmpty() || it in requested }.forEach {
            compose.runOnIdle { screen = it }
            capture(it)
            if(it == "countries") {
                compose.onNodeWithTag("internet_show_packages").performClick()
                capture("packages")
                compose.onNodeWithTag("back_button").performClick()
                compose.onNodeWithTag("internet_show_packages").assertExists()
            }
            if(it == "checkout") {
                compose.onNodeWithTag("checkout_recipient_input").performTextInput("123")
                compose.onNodeWithTag("checkout_confirm_button").performClick()
                compose.runOnIdle { assertEquals(0, confirmations) }
                capture("checkout-validation")
            }
        }
        compose.runOnIdle { screen = "uc"; disabled = true }
        compose.onNodeWithTag("buy_package_visual_0").assertIsNotEnabled()
        capture("uc-sales-disabled")
    }

    @Test fun keyboardAndNativeBackPreserveInputThenDismissPurchase() {
        var checkout by mutableStateOf(true)
        compose.setContent {
            ArianaTheme {
                if(checkout) CheckoutScreen(state,products[0].id,null,null,{ checkout = false },{ _,_,_,_,_ -> })
                else GameDetailsScreen(state,pubg.id,{}, {}, {})
            }
        }
        compose.onNodeWithTag("checkout_recipient_input").performClick().performTextInput("1234567")
        compose.waitForIdle()
        android.os.SystemClock.sleep(800)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null),"reference-visual/${context.resources.displayMetrics.widthPixels}").apply { mkdirs() }
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(directory,"checkout-keyboard.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("checkout_recipient_input").assertExists().assertTextContains("1234567")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("checkout_recipient_input").assertDoesNotExist()
    }
}
