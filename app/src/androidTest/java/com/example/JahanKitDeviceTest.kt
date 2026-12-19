package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.LocalReferenceMenu
import com.example.ui.navigation.*
import com.example.ui.theme.ArianaTheme
import org.junit.*
import org.junit.runner.RunWith
import java.io.File

/** Device-only fixture. The app APK contains none of the reference customer's data.
 * Exercise production composables with in-memory catalog rows, without a session or order writes. */
@RunWith(AndroidJUnit4::class)
class JahanKitDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val now = java.util.Calendar.getInstance().apply { set(2026,11,18,16,11,0) }.timeInMillis
    private val user = UserProfile("kit-user","احمد نوری","","",UserRole.CUSTOMER,Currency.AFN,true,createdAtEpochMs = now)
    private val services = listOf("بسته‌های اینترنت","تماس‌های رایگان","شبکه‌های اجتماعی","شارژ موبایل","سکه‌های بازی",
        "پابجی موبایل","تماس بین‌المللی","ابزارهای آنلاین","خدمات دیگر","بسته‌های پیامک","جم فری‌فایر").mapIndexed { i,name ->
        val type = when(i) {
            0 -> ServiceType.INTERNET_PACKAGE
            3 -> ServiceType.MOBILE_RECHARGE
            4,5,10 -> ServiceType.GAME_TOPUP
            else -> ServiceType.DIGITAL_SERVICE
        }
        GameService("g$i","digital",name,"","","","",type,false,i < 2,true,i)
    }
    private val markets = listOf("ایران" to "+98","ترکیه" to "+90","عراق" to "+964","ترکمنستان" to "+993","تاجیکستان" to "+992")
        .mapIndexed { i,(country,prefix) -> services.first().copy(id = "m$i",marketKind = "internet",countryName = country,
            dialPrefix = prefix,homeOrder = 20+i,isPopular = false) }
    private val networks = listOf("AWCC" to "افغان بیسیم","ROSHAN" to "روشن","ETISALAT" to "اتصالات",
        "ATOMA" to "اتوما","SALAAM" to "سلام").map { (id,name) -> TelecomProvider(id,id,name,name,0L,true) }
    private val plans = listOf("۳ جی‌بی هفته‌وار" to 105L,"۱ جی‌بی روزانه" to 50L,"۱۰ جی‌بی ماهانه" to 390L).mapIndexed { i,(name,price) ->
        ProductPackage("p$i","g0","AWCC",name,"","PACKAGES",name,null,"",price,0,0,true,i,true)
    }
    private val orders = listOf(105L,110L,267L).mapIndexed { i,price ->
        val code = listOf("ETISALAT","AWCC","ROSHAN")[i]
        Order("o$i","JN-10$i",user.id,"recharge","شارژ موبایل","شارژ موبایل",ServiceType.MOBILE_RECHARGE,
            listOf("0780000000","0700000000","0790000000")[i],"",Currency.AFN,price,listOf(OrderStatus.PROCESSING,OrderStatus.COMPLETED,OrderStatus.CANCELLED)[i],
            null,"key$i","",now,now,"{\"face\":$price,\"unit\":\"AFN\",\"code\":\"$code\",\"network\":\"$code\",\"sender\":\"احمد نوری\",\"customer\":\"مریم آزمایشی\",\"for_other\":true}")
    }
    private val state = ArianaAppUiState(authState = AuthUiState.Authenticated(user),
        wallet = Wallet("w",user.id,Currency.AFN,6079,now),games = services,providers = networks,
        products = plans + plans.first().copy(id = "air",gameId = "g3",title = "شارژ موبایل",priceAfn = 100),
        userOrders = orders, banners = listOf(0,3,1,8,9).mapIndexed { i,n ->
            Banner("b$i",services[n].name,"بستهٔ مناسب خود را انتخاب کنید","","",services[n].id,i,true)
        },notifications = listOf("بستهٔ اینترنت شما فعال شد.","شارژ سیم‌کارت شما انجام شد.").mapIndexed { i,t ->
            AppNotification("n$i",user.id,t,"","info",false,now)
        }, userLedger = listOf(
            LedgerTransaction("t1",user.id,"w",LedgerType.ORDER_DEBIT,105,false,Currency.AFN,6184,6079,"o1","",null,"k1",now),
            LedgerTransaction("t2",user.id,"w",LedgerType.MANUAL_DEPOSIT,500,true,Currency.AFN,5684,6184,"r","",null,"k2",now)))
    @Test fun pinPanelRejectsShortInputAndBlocksRepeatWhileBusy() {
        check(InstrumentationRegistry.getInstrumentation().targetContext.packageName.endsWith(".staging"))
        var busy by mutableStateOf(false)
        var message by mutableStateOf("")
        var attempts = 0
        rule.setContent {
            ArianaTheme {
                var value by remember { mutableStateOf("") }
                PurchasePanel(PurchaseReview(plans.first().title, plans.first().amountLabel,
                    moneyCode(plans.first().priceAfn,Currency.AFN),orders.first().recipientId),
                    networks.first(),value,{ value = it },false,busy,message,!busy && value.length == 4,
                    {}, {}, {}, { busy = true; attempts++; value = "" })
            }
        }
        val confirm = rule.onNodeWithText("تأیید")
        val digits = List(4) { kotlin.random.Random.nextInt(10) }.joinToString("")
        rule.onNodeWithTag("purchase_pin").performTextReplacement(digits.take(3))
        confirm.assertIsNotEnabled()
        rule.onNodeWithTag("purchase_pin").performTextReplacement(digits)
        confirm.assertIsEnabled().performClick()
        confirm.assertIsNotEnabled().performTouchInput { click() }
        rule.runOnIdle {
            check(attempts == 1)
            // Simulate a rejected attempt without contacting any authentication service.
            message = "پین درست نیست"
            busy = false
        }
        rule.onNodeWithText("پین درست نیست").assertExists()
        confirm.assertIsNotEnabled()
        rule.runOnIdle { check(attempts == 1) }
    }

    @Test fun fiveNetworksAndIncomplete() {
        val lab=InstrumentationRegistry.getInstrumentation()
        check(lab.targetContext.packageName.endsWith(".staging"))
        val dir=File(lab.targetContext.getExternalFilesDir(null),"v31").apply { mkdirs() }
        rule.setContent { ArianaTheme { MobileRechargeScreen(state, {}, { _,_,_,_-> error("no purchases") }) } }
        val input=rule.onNodeWithTag("recharge_phone")
        val name=rule.onNodeWithTag("recharge_network_name")
        listOf("۰۷۰ ۰۰۰ ۰۰۰۰","0093 79 000 0000","+٩٣٧٨٠٠٠٠٠٠٠","0770000000","0744000000").forEachIndexed { i,phone ->
            input.performTextReplacement(phone)
            name.assertTextEquals(networks[i].persianName)
            rule.onNodeWithTag("recharge_network_logo").assertIsDisplayed()
            val image=rule.onRoot().captureToImage().asAndroidBitmap()
            File(dir,networks[i].code+".png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
            image.recycle()
        }
        input.performTextReplacement("07")
        name.assertDoesNotExist()
        rule.onNodeWithText("انتخاب شبکه مخابراتی").performClick()
        rule.onNodeWithText("روشن").performClick()
        name.assertTextEquals("روشن")
        input.performTextReplacement("0700000000")
        name.assertTextEquals("افغان بیسیم")
    }

    @Test fun capture() {
        val lab = InstrumentationRegistry.getInstrumentation()
        check(lab.targetContext.packageName.endsWith(".staging"))
        val folder = File(lab.targetContext.getExternalFilesDir(null),"kit").apply { mkdirs() }
        var route by mutableStateOf<Any>(RouteHome)
        var menu by mutableStateOf(false)
        var review by mutableStateOf<PurchaseReview?>(null)
        var submissions = 0
        var focus: androidx.compose.ui.focus.FocusManager? = null
        fun go(next: Any) { if (next == RouteMenu) menu = true else route = next }
        fun home() { go(RouteHome) }
        lab.runOnMainSync {
            val a = rule.activity
            a.actionBar?.hide()
            a.enableEdgeToEdge()
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                a.window.attributes = a.window.attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            WindowCompat.getInsetsController(a.window,a.window.decorView).hide(WindowInsetsCompat.Type.systemBars())
            a.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        rule.setContent {
            focus = LocalFocusManager.current
            ArianaTheme {
                CompositionLocalProvider(LocalReferenceMenu provides { menu = true }, LocalCustomerBack provides ::home) {
                    Box(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.displayCutout)) {
                        val tabs = listOf(RouteHome,RouteActions,RouteMenu,RouteOrders,RouteServices)
                        Scaffold(containerColor = Color.White, bottomBar = {
                            LiveRail(tabs.indexOf(route)) { go(tabs[it]) }
                        }) { pads ->
                            val bottom = PaddingValues(bottom = pads.calculateBottomPadding())
                            Box(Modifier.fillMaxSize().padding(bottom).consumeWindowInsets(bottom)) {
                                when (val page = route) {
                                    RouteHome -> LiveHome(state,user,::go)
                                    RouteServices -> LiveCategories(state,::home,::go,{})
                                    RouteInternetPackages -> ServiceMarket(state.copy(games = services + markets),"internet",::home,{ _,_ -> },{}) { back ->
                                        InternetPackagesScreen(state,back,{}, { product,number ->
                                            review = PurchaseReview(product.title,product.amountLabel,moneyCode(product.priceAfn,Currency.AFN),number,user.fullName)
                                        }, { _,_,_,_ -> go(RouteDomesticRecharge) })
                                    }
                                    RouteDomesticRecharge -> MobileRechargeScreen(state.copy(userOrders = orders.map { it.copy(status = OrderStatus.COMPLETED) }),
                                        ::home, { _,face,number,_ ->
                                            check(number == "+93700000000" && face == 105L)
                                            val amount = moneyCode(checkNotNull(face),Currency.AFN)
                                            review = PurchaseReview("شارژ سیم‌کارت",amount,amount,number,user.fullName)
                                        })
                                    RouteActions -> CustomerActions(::home,::go)
                                    RouteWallet -> LiveWallet(state,user,::home,{ go(RouteAddBalance) },{})
                                    RouteAddBalance -> AddBalanceRequestScreen(state,::home) { _,_,_,_,_,_,_ -> submissions++ }
                                    RouteOrders -> OrdersScreen(state) { go(RouteOrderDetails(it)) }
                                    is RouteOrderDetails -> OrderDetailsScreen(state,orders.first { it.id == page.orderId },emptyList(),::home)
                                    RouteFinance -> ReferenceFinanceScreen(state,::home,{}, { go(RouteAddBalance) })
                                    RouteNotifications -> NotificationsScreen(state,::home,{}, {})
                                    RouteProfile -> ProfileScreen(state,{}, {}, {}, {}, {}, ::home)
                                    RouteHawala -> Page("درخواست حواله",::home) {
                                        HawalaForm(user,null,null,null,true,{}, {}, { submissions++ }, {})
                                    }
                                }
                            }
                        }
                        if (menu) CustomerSheet({ menu = false },::go,{})
                        review?.let {
                            var value by remember { mutableStateOf("") }
                            PurchasePanel(it,networks[0],value,{ value = it },false,false,"",value.length == 4,
                                { review = null },{}, {}, { submissions++ })
                        }
                    }
                }
            }
        }
        fun shot(i: Int) {
            rule.runOnIdle { focus?.clearFocus(force = true) }

            rule.waitForIdle()
            rule.onRoot().assertExists()
            android.os.SystemClock.sleep(670)
            val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
            check(bitmap.width == rule.activity.resources.displayMetrics.widthPixels && bitmap.height == (if (android.os.Build.VERSION.SDK_INT >= 30) rule.activity.windowManager.currentWindowMetrics.bounds.height() else 1688))
            File(folder,i.toString().padStart(2,'0')+".png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
        }
        fun enterTestPin() = rule.onNodeWithTag("purchase_pin").performTextReplacement(
            List(4) { kotlin.random.Random.nextInt(10) }.joinToString(""))
        fun tap(name: String) = rule.onNodeWithText(name).performClick()
        fun tab(i: Int) = rule.onNodeWithTag("customer_tab_$i").performClick()
        fun fill(tag: String, value: String) = rule.onNodeWithTag(tag).performTextReplacement(value)
        rule.waitForIdle()
        android.os.SystemClock.sleep(2500)
        tab(4); tab(0); shot(1)
        rule.onNodeWithTag("customer_balance", useUnmergedTree = true).assertExists()
        tab(4); shot(2)
        tap(services.first().name); shot(3)
        tap("افغانستان"); shot(4)
        tap(networks.first().name); fill("internet_phone","0700000000"); shot(5)
        tap(plans.first().title); enterTestPin(); shot(6)
        tap("لغو"); rule.onNodeWithTag("internet_phone").assertTextContains("0700000000")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        tap(networks.first().name)
        rule.onNodeWithTag("internet_phone").assertTextContains("0700000000")
        tab(0); tap("شارژ افغانستان")
        fill("recharge_phone","0700000000"); fill("amount_input","105"); shot(7)
        tap("ارسال به مقصد"); enterTestPin(); shot(8); tap("لغو")
        rule.onNodeWithTag("amount_input").assertTextContains("105")
        tab(1); shot(9); tap("کیف پول من"); shot(10)
        tap("افزایش موجودی"); shot(11)
        tab(3); shot(12)
        tap("#JN-101"); shot(13)
        tab(0); tab(2); shot(14)
        rule.onNode(hasText("گزارش مالی") and hasClickAction()).performClick(); shot(15)
        tab(0); rule.onNodeWithContentDescription("اعلان‌ها").performClick(); shot(16)
        tab(0); tap(user.fullName); shot(17)
        tab(1); tap("درخواست حواله"); shot(18)
        tab(3); tap("همه"); tap("تکمیل")
        rule.onNodeWithText("#JN-101").assertExists()
        rule.onNodeWithText("#JN-100").assertDoesNotExist()
        rule.runOnIdle { check(submissions == 0) }
    }

    /** Additional real Compose surfaces on an isolated emulator. Every input and product is
     * synthetic and exists only in this test. Never request a session, send a code or place an order. */
    @Test fun captureMore() {
        val lab = InstrumentationRegistry.getInstrumentation()
        check(lab.targetContext.packageName.endsWith(".staging"))
        val folder = File(lab.targetContext.getExternalFilesDir(null),"kit-extra").apply { mkdirs() }
        val game = services[5].copy(requiresPlayerId = true, imageKey = "pubg")
        val packages = listOf(60,300,600).mapIndexed { i, n ->
            ProductPackage("extra$i",game.id,null,"$n UC","","PACKAGES","$n UC",null,
                "بستهٔ آزمایشی",listOf(63L,285L,560L)[i],0,0,true,i,true)
        }
        val fixture = state.copy(games = services.map { if(it.id==game.id) game else it },
            products = state.products + packages, banners = emptyList(),
            categories = listOf(ServiceCategory("digital","digital","خدمات", CategoryType.GAMES,0,true)))
        val fx = fixture.copy(authState = AuthUiState.Authenticated(user.copy(currency=Currency.TOMAN)),
            wallet = fixture.wallet!!.copy(currency=Currency.TOMAN,balanceMinor=1000000L),
            products = listOf(fixture.products.first { it.id=="air" }.copy(priceToman=25000)))
        var page by mutableStateOf<Any>(RouteHome)
        var focus: androidx.compose.ui.focus.FocusManager? = null
        var attemptedWrites = 0
        fun go(next: Any) { page = next }
        fun home() = go(RouteHome)
        lab.runOnMainSync {
            val a = rule.activity
            a.actionBar?.hide()
            a.enableEdgeToEdge()
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                a.window.attributes = a.window.attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            WindowCompat.getInsetsController(a.window,a.window.decorView).hide(WindowInsetsCompat.Type.systemBars())
            a.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        rule.setContent {
            focus = LocalFocusManager.current
            ArianaTheme {
                CompositionLocalProvider(LocalReferenceMenu provides { go(RouteMenu) }, LocalCustomerBack provides ::home) {
                    val tabs = listOf(RouteHome,RouteActions,RouteMenu,RouteOrders,RouteServices)
                    val auth = page in listOf<Any>(RouteWelcome,RouteLogin,RouteRegister,"currency","login-error")
                    Scaffold(containerColor = Color.White, bottomBar = {
                        if (!auth) LiveRail(tabs.indexOf(page)) { go(tabs[it]) }
                    }) { pads ->
                        val bottom = PaddingValues(bottom = pads.calculateBottomPadding())
                        Box(Modifier.fillMaxSize().padding(bottom).consumeWindowInsets(bottom)) {
                            key(page) {
                                when (val current = page) {
                                    RouteHome -> LiveHome(fixture,user,::go)
                                    RouteServices -> LiveCategories(fixture,::home,::go,{})
                                    RouteMenu -> LiveMenu(::home,::go,{ attemptedWrites++ })
                                    RouteWelcome -> WelcomePage({ go(RouteLogin) }, { go(RouteRegister) }, {},
                                        com.example.R.drawable.jahan_orbit,androidx.compose.ui.res.stringResource(com.example.R.string.app_name))
                                    RouteLogin, "login-error" -> LoginScreen(
                                        backendMode = com.example.data.repository.BackendMode.LiveSupabase,
                                        isOnline = true, isLoading = false,
                                        errorMessage = if(current=="login-error") "ارتباط برقرار نشد." else null,
                                        infoMessage = null, onLogin = { _,_ -> attemptedWrites++ },
                                        onQuickDemoLogin = { attemptedWrites++ }, onRecoverAccount = { attemptedWrites++ },
                                        onNavigateToRegister = { go(RouteRegister) }, onClearMessages = {},
                                        onBack = { go(RouteWelcome) })
                                    RouteRegister -> CustomerApplication { go(RouteWelcome) }
                                    "currency" -> CurrencySelectionScreen(user,false,null,{ attemptedWrites++ })
                                    RouteIdentity -> ReferenceFrame { IdentityPage("",user.fullName,::home,::home) }
                                    is RouteSettingsSupport -> SettingsAndSupportScreen(fixture,current.section,::home,
                                        { _,_ -> attemptedWrites++ },{ _,_ -> attemptedWrites++ },{}, {})
                                    RouteSearch -> SearchScreen(fixture,::home,{ go(RouteGameDetails(it)) },
                                        {}, {}, { go(RouteCheckout(it)) })
                                    is RouteGameDetails -> GameDetailsScreen(fixture,current.gameId,::home,{},
                                        { go(RouteCheckout(it.id)) })
                                    is RouteCheckout -> CheckoutScreen(fixture,current.productId,null,null,::home,
                                        { _,_,_,_,_ -> attemptedWrites++ })
                                    "fx" -> CheckoutScreen(fx,"air",50L,"+93700000000",::home,{ _,_,_,_,_ -> attemptedWrites++ })
                                    RouteWallet -> LiveWallet(fixture,user,::home,{}, { go(RouteTransactions) })
                                    RouteTransactions -> HistoryPage(fixture,::home,::home)
                                    is RouteOrderConfirmation -> OrderConfirmationScreen(orders[1],{ go(RouteOrderDetails(it)) },::home)
                                    is RouteOrderDetails -> OrderDetailsScreen(fixture,orders[1],emptyList(),::home)
                                    "offline" -> LiveHome(fixture.copy(isOnline=false),user,::go)
                                    "loading" -> OrderDetailsScreen(fixture,null,emptyList(),::home)
                                    "empty" -> NotificationsScreen(fixture.copy(notifications=emptyList()),::home,{}, {})
                                    RouteDomesticRecharge -> MobileRechargeScreen(fixture,::home,{ _,_,_,_ -> attemptedWrites++ })
                                    else -> error("Unmapped synthetic preview route")
                                }
                            }
                        }
                    }
                }
            }
        }
        fun open(route: Any) = rule.runOnIdle { go(route) }
        fun tap(name: String) = rule.onNodeWithText(name).performClick()
        fun tag(id: String) = rule.onNodeWithTag(id)
        fun shot(name: String, dialog: Boolean = false) {
            rule.runOnIdle { focus?.clearFocus(force=true) }
            rule.waitForIdle()
            android.os.SystemClock.sleep(350)
            val bitmap = if (dialog) {
                val automation = lab.uiAutomation
                rule.waitUntil(timeoutMillis = 12000) {
                    val target = lab.targetContext.packageName
                    automation.rootInActiveWindow?.packageName?.toString() == target ||
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(
                            automation.executeShellCommand("dumpsys window windows | grep mCurrentFocus")
                        ).bufferedReader().use { it.readText() }.contains(" $target/")
                }
                checkNotNull(lab.uiAutomation.takeScreenshot())
            } else rule.onRoot().captureToImage().asAndroidBitmap()
            try {
                check(bitmap.width == rule.activity.resources.displayMetrics.widthPixels && bitmap.height == (if (android.os.Build.VERSION.SDK_INT >= 30) rule.activity.windowManager.currentWindowMetrics.bounds.height() else 1688))
                File(folder,"$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
            } finally { bitmap.recycle() }
        }

        rule.onNodeWithTag("customer_balance",useUnmergedTree=true).assertExists()
        shot("19-Home-Service-Slider")
        rule.onNodeWithContentDescription("پنهان کردن موجودی").performClick()
        rule.onNodeWithContentDescription("نمایش موجودی").assertExists()
        shot("20-Home-Private")
        rule.onNodeWithText("جستجوی بسته‌ها").performScrollTo()
        rule.onNodeWithText(services.last().name).assertIsDisplayed()
        shot("21-Home-Last-Row")
        tap("جستجوی بسته‌ها")
        tag("search_bar").assertExists()
        shot("22-Search")
        rule.onNode(hasSetTextAction()).performTextReplacement("UC")
        shot("23-Search-Results")
        open(RouteServices)
        tap(game.name)
        tag("catalog_package_details_extra0").assertExists()
        shot("24-Game-Packages")
        tap("متنوع")
        rule.onNodeWithText("بسته‌ای موجود نیست").assertExists()
        shot("25-Game-Empty")
        tap("راهنمای خرید")
        shot("26-Game-Guide")
        tap("بسته‌ها")
        tag("catalog_package_details_extra0").performClick()
        rule.onNodeWithTag("catalog_package_dialog_extra0",useUnmergedTree=true).assertExists()
        shot("27-Package-Details",dialog=true)
        tap("بستن")
        tag("buy_package_extra0").assertIsEnabled().performClick()
        tag("checkout_recipient_input").assertExists()
        shot("28-Checkout",dialog=true)
        open("fx")
        rule.onNodeWithText("50 افغانی").assertExists()
        shot("29-AFN-Toman-Review",dialog=true)

        open(RouteWallet)
        tap("همه تراکنش‌ها")
        shot("30-Ledger")
        tap("جستجو و فیلتر")
        tag("ledger_search").assertExists()
        shot("31-Ledger-Filters")
        tag("ledger_search").performTextReplacement("00000000")
        tap("نمایش نتیجه")
        rule.onNodeWithText("نتیجه‌ای پیدا نشد").assertExists()
        shot("32-Ledger-Empty")
        open(RouteOrderConfirmation(orders[1].id))
        shot("33-Order-Confirmation")
        tag("view_created_order_button").performScrollTo().performClick()
        rule.onNodeWithText("جزئیات و رسید", substring=true).performClick()
        shot("34-Order-Receipt")
        rule.onNodeWithText("تاریخچه وضعیت سفارش").performScrollTo()
        shot("35-Order-History")
        open(RouteMenu); shot("36-Account-Menu")
        tap("پشتیبانی"); shot("37-Support")
        for (section in listOf("account","language","security","about")) {
            open(RouteSettingsSupport(section))
            shot("38-Settings-$section")
        }
        open(RouteIdentity); shot("39-Identity")
        open(RouteWelcome); shot("40-Welcome")
        tap("ورود"); tag("login_submit_button").assertIsNotEnabled()
        shot("41-Login")
        tap("بازیابی حساب؟")
        rule.onNodeWithText("ارسال درخواست").assertIsNotEnabled()
        shot("42-Recovery",dialog=true)
        tap("کد مدیر دارم")
        tag("manager_activation_code").assertExists()
        rule.onNodeWithText("ثبت رمز").assertIsNotEnabled()
        // The activation dialog is FLAG_SECURE. Verify the controls without capturing it.
        tap("بستن")
        tag("go_to_register_button").performClick()
        shot("43-Registration")
        tag("registration_next").performScrollTo().performClick()
        tag("registration_next").performScrollTo()
        shot("44-Registration-Validation")
        val secret = java.util.UUID.randomUUID().toString()
        val pin = List(4) { kotlin.random.Random.nextInt(10) }.joinToString("")
        mapOf("name" to "کاربر آزمایشی","phone" to "0700000000","password" to secret,
            "confirm" to secret,"pin" to pin,"repeat_pin" to pin,"document" to "00000000").forEach { (field,value) ->
            tag("registration_$field").performTextReplacement(value)
        }
        tag("registration_next").performScrollTo().performClick()
        tag("registration_submit").assertIsNotEnabled()
        shot("45-Identity-Uploads")
        open("currency"); shot("46-Currency")
        open("login-error"); shot("47-Login-Error")
        open("offline"); shot("48-Offline")
        open("loading"); shot("49-Loading")
        open("empty"); shot("50-Notifications-Empty")
        open(RouteDomesticRecharge); shot("51-Recharge-Empty")
        rule.runOnIdle { check(attemptedWrites == 0) }
    }
}
