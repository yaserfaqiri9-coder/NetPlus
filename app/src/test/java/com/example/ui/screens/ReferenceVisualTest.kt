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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Synthetic UI-only fixtures. Never instantiate a repository or connect to Supabase. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
open class ReferenceVisualTest {
    @get:Rule val compose = createComposeRule()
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

    private val foreign = state.copy(
        authState = AuthUiState.Authenticated(user.copy(currency=Currency.USD)),
        wallet = state.wallet!!.copy(currency=Currency.USD),
        products = listOf(products.first().copy(gameId=recharge.id, providerId="visual-provider-0",
            title="شارژ 100 افغانی",priceAfn=100,priceUsdMinor=125,priceToman=25000)))
    @Test fun captureCustomerScreensAndVerifyPurchaseAndCountryControls() {
        var screen by mutableStateOf("home")
        var disabled by mutableStateOf(false)
        var confirmations = 0
        var hostView: View? = null
        compose.setContent {
            hostView = LocalView.current
            ArianaTheme {
                Scaffold(containerColor = ArianaColors.Background, bottomBar = {
                    val tab = listOf("home","services","orders","wallet","menu").indexOf(if(screen=="offline") "home" else screen)
                    if (tab >= 0) LiveRail(tab) {}
                }) { padding ->
                    Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()).consumeWindowInsets(PaddingValues(bottom = padding.calculateBottomPadding()))) {
                        when(screen) {
                            "services" -> LiveCategories(state,{},{},{})
                            "welcome" -> WelcomePage({},{},{},com.example.R.drawable.jahan_orbit,androidx.compose.ui.res.stringResource(com.example.R.string.app_name))
                            "identity" -> ReferenceFrame { IdentityPage("","کاربر آزمایشی",{}, {}) }
                            "about" -> SettingsAndSupportScreen(state,"about",{}, { _,_ -> },{ _,_ -> },{}, {})
                            "language" -> SettingsAndSupportScreen(state,"language",{}, { _,_ -> },{ _,_ -> },{}, {})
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
                            "menu" -> LiveMenu({}, {}, {})
                            "finance" -> ReferenceFinanceScreen(state,{}, {})
                            "home" -> LiveHome(state,user,{})
                            "countries" -> InternetPackagesScreen(state, {}, {})
                            "direct" -> MobileRechargeScreen(foreign, {}, { _,_,_,_ -> },initialPhone="0700000000")
                            "fx-review" -> CheckoutScreen(foreign,products[0].id,50L,"+93700000000",{}, { _,_,_,_,_ -> confirmations++ })
                            "decision" -> CustomerDecisionAlert("visual-fixture",listOf(AppNotification("visual-decision-" + org.robolectric.RuntimeEnvironment.getApplication().resources.configuration.screenWidthDp,"visual-fixture",
                                "درخواست شارژ تأیید شد","موجودی کیف پول شما افزایش یافت.","wallet",false,System.currentTimeMillis()+10000)),true) {}
                            "uc" -> GameDetailsScreen(if(disabled) state.copy(products = products.map { it.copy(isActive = false, catalogVisible = true) }) else state, pubg.id, {}, {}, {})
                            "orders" -> OrdersScreen(state, {})
                            "wallet" -> LiveWallet(state,user,{},{},{})
                            "deposit" -> AddBalanceRequestScreen(state, {}, { _,_,_,_,_,_,_ -> })
                            "transactions" -> HistoryPage(state,{}, {})
                            "products" -> GamesListScreen(state,"games",{}, {})
                            "search" -> SearchScreen(state,{}, {}, {}, {}, {})
                            "profile" -> ProfileScreen(state,{}, {}, {}, {}, {}, onBack = {})
                            "notifications" -> NotificationsScreen(state,{}, {}, {})
                            "checkout" -> CheckoutScreen(state,products[0].id,null,null,{}, { _,_,_,_,_ -> confirmations++ })
                            "dialog" -> ConfirmationDialog("تأیید سفارش","جزئیات سفارش آزمایشی",onConfirm = {},onDismiss = {})
                            "error" -> ErrorState("ارتباط برقرار نشد.")
                            "loading" -> LoadingState()
                            "offline" -> LiveHome(state.copy(isOnline = false),user,{})
                        }
                    }
                }
            }
        }
        val directory = File("build/v13-visual/"+org.robolectric.RuntimeEnvironment.getApplication().resources.configuration.screenWidthDp).apply { mkdirs() }
        fun capture(name: String) {
            compose.waitForIdle()
            // Robolectric has no live compositor for PixelCopy. Draw the actual Compose view
            // with native Skia; emulator captures are recorded separately.
            lateinit var bitmap: Bitmap
            compose.runOnIdle {
                val view = checkNotNull(hostView).rootView
                bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                view.draw(canvas)
                // Compose dialogs have their own window outside the activity's root.
                val wm = Class.forName("android.view.WindowManagerGlobal")
                val instance = wm.getMethod("getInstance").invoke(null)
                val views = wm.getDeclaredField("mViews").apply { isAccessible = true }.get(instance) as List<*>
                for (overlay in views.filterIsInstance<View>().dropWhile { it !== view }.drop(1)) {
                    canvas.save()
                    canvas.translate((view.width - overlay.width) / 2f, (view.height - overlay.height) / 2f)
                    overlay.draw(canvas)
                    canvas.restore()
                }
            }
            File(directory,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
            println("Captured $name ${bitmap.width}x${bitmap.height}")
        }
        listOf("home","services","welcome","identity","about","language","countries","direct","fx-review","decision","uc","orders","wallet","deposit","transactions","products","search","profile","notifications","checkout","dialog","error","loading","offline","login","register","currency","settings","support","security","order-details","order-confirmation","menu","finance").forEach {
            compose.runOnIdle { screen = it }
            if(it == "direct") {
                compose.onNodeWithTag("amount_input").performTextInput("50")
                // The reference puts the unit in the card header and the amount below.
                fun amountCard(label: String, unit: String, value: String) {
                    val header = hasAnyDescendant(hasText(label)) and hasAnyDescendant(hasText(unit))
                    compose.onNode(hasText(value) and hasAnyAncestor(header and hasTestTag(if (unit == "AFN") "recharge_face" else "recharge_debit")), useUnmergedTree = true).assertExists()
                }
                amountCard("کسر از کیف پول", "USD", "0.63")
                amountCard("مبلغ شارژ", "AFN", "50")
            }
            if(it == "fx-review") {
                compose.onNodeWithText("0.63 دالر").assertExists()
                compose.onNodeWithText("50 افغانی").assertExists()
                compose.onNodeWithText("شارژ 100 افغانی").assertDoesNotExist()
            }
            if(it == "decision") compose.onNodeWithText("دیدن اعلان‌ها").assertExists()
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
}
