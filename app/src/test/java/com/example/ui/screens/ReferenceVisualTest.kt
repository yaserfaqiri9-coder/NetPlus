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
        ProductPackage("visual_$i",pubg.id,null,"$amount UC","","PACKAGES","$amount UC",null,"مشخصات آزمایشی",price,0,0,true,i)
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
        var screen by mutableStateOf("home")
        var disabled by mutableStateOf(false)
        var confirmations = 0
        var hostView: View? = null
        compose.setContent {
            hostView = LocalView.current
            ArianaTheme {
                Scaffold(containerColor = ArianaColors.Background, bottomBar = {
                    BottomNavigation(when(screen) { "orders" -> BottomNavTab.ORDERS; "transactions" -> BottomNavTab.TRANSACTIONS; "wallet" -> BottomNavTab.WALLET; else -> BottomNavTab.HOME }, { })
                }) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        when(screen) {
                            "home" -> HomeDashboardScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
                            "countries" -> InternetPackagesScreen(state, {}, {})
                            "direct" -> MobileRechargeScreen(state, {}, { _,_,_ -> })
                            "uc" -> GameDetailsScreen(if(disabled) state.copy(products = products.map { it.copy(isActive = false, catalogVisible = true) }) else state, pubg.id, {}, {}, {})
                            "orders" -> OrdersScreen(state, {})
                            "wallet" -> WalletScreen(state, {}, {})
                            "deposit" -> AddBalanceRequestScreen(state, {}, { _,_,_,_,_,_,_ -> })
                            "transactions" -> TransactionHistoryScreen(state, {})
                            "products" -> GamesListScreen(state,"games",{}, {})
                            "search" -> SearchScreen(state,{}, {}, {}, {}, {})
                            "profile" -> ProfileScreen(state,{}, {}, {}, {}, {})
                            "notifications" -> NotificationsScreen(state,{}, {}, {})
                            "checkout" -> CheckoutScreen(state,products[0].id,null,null,{}, { _,_,_,_,_ -> confirmations++ })
                            "dialog" -> ConfirmationDialog("تأیید سفارش","جزئیات سفارش آزمایشی",onConfirm = {},onDismiss = {})
                            "error" -> ErrorState("ارتباط برقرار نشد.")
                            "loading" -> LoadingState()
                            "offline" -> HomeDashboardScreen(state.copy(isOnline = false), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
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
                view.draw(Canvas(bitmap))
            }
            File(directory,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            println("Captured $name ${bitmap.width}x${bitmap.height}")
        }
        listOf("home","countries","direct","uc","orders","wallet","deposit","transactions","products","search","profile","notifications","checkout","dialog","error","loading","offline").forEach {
            compose.runOnIdle { screen = it }
            capture(it)
            if(it == "countries") {
                compose.onNodeWithTag("country_0").performClick()
                capture("packages")
                compose.onNodeWithTag("back_button").performClick()
                compose.onNodeWithTag("country_0").assertExists()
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
