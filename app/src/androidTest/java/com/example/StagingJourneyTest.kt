package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Run against a provisioned loopback Staging only. Credentials are supplied by the test operator. */
class StagingJourneyTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val args get()=InstrumentationRegistry.getArguments()
    private fun find(m:SemanticsMatcher):SemanticsNodeInteraction {
        try { ui.waitUntil(20000){ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()} }
        catch(e:androidx.compose.ui.test.ComposeTimeoutException){capture("last-screen");throw AssertionError("Missing "+m.description,e)}
        return ui.onAllNodes(m).onFirst()
    }
    private fun click(m:SemanticsMatcher){
        val node=find(m)
        runCatching {node.performScrollTo()}
        node.performClick()
        ui.waitForIdle()
        android.os.SystemClock.sleep(260)
    }
    private fun text(value:String)=hasText(value)
    private fun write(m:SemanticsMatcher,value:String) {
        val node=find(m);runCatching{node.performScrollTo()};node.performTextReplacement(value)
    }
    private fun login(id:String,pass:String,manager:Boolean=false){
        click(text("ورود") and hasClickAction())
        if(manager) click(hasTestTag("segment_1"))
        write(hasTestTag("login_identifier_input"),id)
        write(hasTestTag("login_password_input"),pass)
        click(hasTestTag("login_submit_button"))
    }
    private fun capture(name:String) {
        ui.waitForIdle()
        val instrument=InstrumentationRegistry.getInstrumentation()
        instrument.waitForIdleSync()
        android.os.SystemClock.sleep(650)
        val picture=instrument.uiAutomation.takeScreenshot()
        val file=java.io.File(instrument.targetContext.getExternalFilesDir(null),name+".png")
        file.outputStream().use { check(picture.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
        picture.recycle()
    }
    private fun managerDashboard() {
        find(hasTestTag("assistance_totp") or text("مدیریت خدمات و بسته‌ها"))
        if(ui.onAllNodes(hasTestTag("assistance_totp")).fetchSemanticsNodes().isNotEmpty()){
            write(hasTestTag("assistance_totp"),args.getString("otp").orEmpty());click(text("تأیید رمزساز"))
        }
        find(text("مدیریت خدمات و بسته‌ها"))
    }
    @Test fun stageJourney() {
        val phase=args.getString("phase")
        assumeTrue(BuildConfig.APPLICATION_ID.endsWith(".staging") && BuildConfig.API_URL=="https://localhost:18443" && phase!=null)
        val phone=args.getString("phone").orEmpty()
        val password=args.getString("password").orEmpty()
        when(phase){
            "welcomeArt" -> {
                find(text("ثبت نام با موبایل"));capture("welcome")
                val ctx=InstrumentationRegistry.getInstrumentation().targetContext
                val icon=ctx.packageManager.getApplicationIcon(ctx.packageName)
                val bmp=android.graphics.Bitmap.createBitmap(256,256,android.graphics.Bitmap.Config.ARGB_8888)
                icon.setBounds(0,0,256,256);icon.draw(android.graphics.Canvas(bmp))
                java.io.File(ctx.getExternalFilesDir(null),"launcher.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
            }
            "adminCredit" -> {
                managerDashboard();click(text("مشتریان"));write(hasSetTextAction(),phone)
                click(text("Stage Buyer") and hasClickAction());find(text("جزئیات و شارژ دستی کاربر"))
                write(hasTestTag("amount_input"),"۱۰")
                write(hasTestTag("admin_credit_reference"),"STAGE-DESIGN-CASH-10")
                write(hasTestTag("admin_credit_note"),"وصول آزمایشی")
                click(text("بررسی شارژ از صندوق"));find(text("تأیید انتقال از صندوق"))
                click(text("وصول پرداخت را تأیید می‌کنم"))
                ui.waitUntil(20000){ui.onAllNodes(hasText("STAGE-DESIGN-CASH-10") and hasSetTextAction()).fetchSemanticsNodes().isEmpty()}
            }
            "serviceCreate" -> {
                managerDashboard();click(text("مدیریت خدمات و بسته‌ها"));click(text("بازی‌ها و خدمات"));click(text("+ افزودن بازی یا خدمت"))
                write(hasTestTag("catalog_service_name"),"Stage Gems")
                click(hasTestTag("catalog_service_category"));click(hasTestTag("catalog_service_category_option_lab"))
                click(hasTestTag("catalog_service_image"));click(hasTestTag("catalog_service_image_option_freefire"))
                click(hasTestTag("catalog_service_active"));click(hasTestTag("catalog_editor_save"))
            }
            "serviceRead" -> {click(text("خدمات"));click(text("Stage Gems") and hasClickAction());find(text("بسته‌ای موجود نیست"))}
            "dashboardDesign" -> { managerDashboard();capture("manager") }
            "internetDesign" -> {
                click(text("بستهٔ انترنت افغانستان"));click(hasTestTag("country_0"));click(text("مشاهده محصولات"))
                click(text("اینترنت"));click(text("تایید خرید"));find(hasText("بستهٔ روزانه",substring=true))
            }
            "mobileOrder" -> {
                click(text("شارژ موبایل افغانستان"));write(hasTestTag("recharge_phone"),phone)
                click(hasTestTag("buy_package_stage-awcc"));find(text("افغان بیسیم"))
                click(hasTestTag("checkout_confirm_button"));find(text("سفارش شما ثبت شد"))
            }
            "customerTour" -> {
                fun back(){InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);ui.waitForIdle()}
                click(text("خدمات"));click(text("تازه‌سازی خدمات"));click(text("بازی آزمایشی") and hasClickAction())
                click(hasTestTag("catalog_package_details_lab-pack"))
                find(hasTestTag("catalog_package_dialog_lab-pack"))
                back()
                back()
                click(text("سفارش‌های من"));click(hasTestTag("order_card_"+phone));find(text("جزئیات سفارش"));back()
                click(text("کیف پول"));find(text("کیف پول من"));click(text("فیلتر"));find(text("تاریخچه"));back()
                click(text("شارژ حساب"));find(text("شارژ موجودی کیف پول"));back()
                click(text("حساب من"));click(text("اطلاعات کاربر"));find(text("پروفایل من"));back()
                click(text("حساب کاربری"));find(text("پروفایل و حساب کاربری"))
                listOf("معلومات حساب","تنظیمات امنیتی و رمز عبور","پشتیبانی و تماس با ما","درباره NetPlus و قوانین").forEach {
                    click(text(it));find(text("تنظیمات و پشتیبانی"));back()
                }
                back();click(text("اعلان‌ها"));back();click(text("گزارش مالی"));click(text("مشاهده تراکنش‌ها"));find(text("تاریخچه"));back();back()
                click(text("همهٔ بسته‌ها"))
            }
            "adminTour" -> {
                fun back(){InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);ui.waitForIdle()}
                managerDashboard();capture("manager");click(text("مدیریت خدمات و بسته‌ها"))
                listOf("بسته‌ها و قیمت","بازی‌ها و خدمات","اپراتورها","دسته‌بندی‌ها","بنرها").forEach { tab ->
                    click(text(tab));click(hasText("+ افزودن",substring=true));find(hasTestTag("catalog_editor_save"));click(text("انصراف"))
                }
                back();click(hasText("گزارش فروش، دفتر مالی",substring=true));back()
                click(text("روش‌های پرداخت شارژ"));back();click(text("پرداخت‌ها"));click(text("مشتریان"))
                click(text("Stage Buyer"));find(text("جزئیات و شارژ دستی کاربر"));back()
                click(text("بیشتر"));click(text("سفارش‌ها"))
            }
            "livePrice" -> {
                click(text("بازی آزمایشی"))
                val tag=hasTestTag("catalog_package_details_"+phone)
                find(tag)
                val old=tag and hasText("۳۶",substring=true)
                val changed=tag and hasText("۳۷",substring=true)
                val asciiOld=tag and hasText("36",substring=true)
                val asciiChanged=tag and hasText("37",substring=true)
                find(old or asciiOld)
                java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),"waiting-price").writeText("ready")
                ui.waitUntil(75000){ui.onAllNodes(changed or asciiChanged).fetchSemanticsNodes().isNotEmpty()}
            }
            "catalogCreate","catalogPrice","catalogPause" -> {
                managerDashboard();capture("manager");click(text("مدیریت خدمات و بسته‌ها"))
                if(phase=="catalogCreate"){
                    click(text("+ افزودن بسته جدید"))
                    write(hasTestTag("catalog_product_title"),phone)
                    click(hasTestTag("catalog_product_service"));click(hasTestTag("catalog_product_service_option_lab"))
                    write(hasTestTag("catalog_product_amount"),"۶۰ UC")
                    click(hasTestTag("catalog_product_visible"));click(hasTestTag("catalog_product_active"))
                }else{
                    val edit=hasTestTag("edit_"+phone)
                    ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().indices.forEach { index ->
                        runCatching { ui.onAllNodes(hasScrollAction())[index].performScrollToNode(edit) }
                    }
                    click(edit)
                }
                if(phase=="catalogPause")click(hasTestTag("catalog_product_active"))
                else write(hasTestTag("catalog_price_afn"),if(phase=="catalogCreate") "35" else "36")
                click(hasTestTag("catalog_editor_save"))
                find(hasText("ذخیره",substring=true) or text("مدیریت محصولات و کاتالوگ"))
            }
            "rechargeDesign" -> {
                click(text("شارژ موبایل افغانستان"))
                val number=hasTestTag("recharge_phone")
                click(number);write(number,"۰۷۰۱");find(text("افغان بیسیم"))
                write(number,"+93791000123");find(text("روشن"))
                write(number,"۰۷۲۰");click(text("انتخاب شبکه مخابراتی"));click(text("روشن"))
                write(number,"");find(text("انتخاب شبکه مخابراتی"))
                write(number,"۰۷۰۱۰۰۰۱۲۳");find(text("افغان بیسیم"));capture("recharge-keyboard")
                ui.activity.runOnUiThread { val ime=ui.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager;ime.hideSoftInputFromWindow(ui.activity.window.decorView.windowToken,0) }
                ui.waitForIdle(); capture("recharge")
                click(hasTestTag("buy_package_stage-awcc"));find(hasTestTag("checkout_recipient_input")).assertTextContains("+93701000123")
                find(text("افغان بیسیم"));capture("recharge-review")
            }
            "detailsDesign" -> {
                click(text("بازی آزمایشی"));find(hasTestTag("buy_package_lab-pack"));capture("customer-detail")
            }
            "inspectPrice","inspectPaused" -> {
                click(text("بازی آزمایشی"))
                val tag=hasTestTag("buy_package_"+phone)
                find(tag).let { if(phase=="inspectPaused")it.assertIsNotEnabled() else it.assertIsEnabled() }
            }
            "guest","guestReturn" -> {
                click(text("ورود میهمان"));click(text("افغانی"));click(text("بازی آزمایشی"))
                click(hasText("بسته آزمایشی",substring=true));click(text("خیر"))
                click(hasText("بسته آزمایشی",substring=true));click(text("ورود به حساب کاربری"))
                find(hasTestTag("login_identifier_input"))
                if(phase=="guestReturn"){
                    write(hasTestTag("login_identifier_input"),phone)
                    write(hasTestTag("login_password_input"),password)
                    click(hasTestTag("login_submit_button"))
                    find(hasTestTag("checkout_recipient_input"))
                }
            }
            "register" -> {
                click(text("ثبت نام با موبایل"))
                listOf("نام و تخلص" to "Stage Buyer","شماره موبایل" to phone,"شماره تذکره" to "1234567",
                    "رمز عبور" to password,"تأیید رمز عبور" to password).forEach{(field,value)->write(hasContentDescription(field),value)}
                click(text("ارسال درخواست"));find(hasText("پس از بررسی",substring=true))
            }
            "pending","customer","manager","rejected" -> {
                login(phone,password,manager = phase == "manager")
                when(phase){
                    "pending"->find(hasText("در انتظار تأیید مدیر",substring=true))
                    "rejected"->find(hasText("درخواست رد شد",substring=true))
                    "customer"->find(text("Stage Buyer"))
                    else->find(hasTestTag("assistance_totp"))
                }
            }
            "approve","reject" -> {
                find(hasTestTag("assistance_totp") or text("درخواست‌های ثبت‌نام"))
                if(ui.onAllNodes(hasTestTag("assistance_totp")).fetchSemanticsNodes().isNotEmpty()){
                    write(hasTestTag("assistance_totp"),args.getString("otp").orEmpty());click(text("تأیید رمزساز"))
                }
                find(text("درخواست‌های ثبت‌نام"));click(text("تازه‌سازی درخواست‌ها"));click(hasText(phone,substring=true))
                if(phase=="approve"){click(isToggleable());click(text("تأیید حساب"))}
                else {write(hasSetTextAction(),"اصلاح مدرک آزمایشی");click(text("رد درخواست"))}
                find(text("تصمیم ثبت شد."))
            }
            "charge","purchase","interrupted"->{
                click(text("بازی آزمایشی"));click(hasTestTag("buy_package_lab-pack"))
                write(hasTestTag("checkout_recipient_input"),phone)
                if(phase=="charge"){
                    click(text("شارژ و بازگشت به این خرید"))
                    click(hasText("روش آزمایشی",substring=true))
                    write(hasTestTag("amount_input"),"۱۲٫۵۰")
                    write(hasTestTag("deposit_reference"),"STAGE-"+phone)
                    click(hasTestTag("submit_deposit_request_button"));find(hasText("بدون اعشار",substring=true))
                    write(hasTestTag("amount_input"),"120");click(hasTestTag("submit_deposit_request_button"))
                    find(hasTestTag("checkout_recipient_input")).assertTextContains(phone)
                 }else{click(hasTestTag("checkout_confirm_button"));if(phase=="purchase")find(text("سفارش شما ثبت شد")) else find(hasText("اینترنت",substring=true) or hasText("ثبت سفارش تأیید نشد",substring=true) or text("سفارش شما ثبت شد") or hasText("اتصال",substring=true))}
            }
            "reviewDeposit","finish","cancel"->{
                find(hasTestTag("assistance_totp") or text("درخواست‌های ثبت‌نام"))
                if(ui.onAllNodes(hasTestTag("assistance_totp")).fetchSemanticsNodes().isNotEmpty()){
                    write(hasTestTag("assistance_totp"),args.getString("otp").orEmpty());click(text("تأیید رمزساز"))
                }
                if(phase=="reviewDeposit"){
                    click(text("پرداخت‌ها"));click(text("تأیید و شارژ حساب"))
                    ui.waitUntil(15000){ui.onAllNodes(text("تأیید و شارژ حساب")).fetchSemanticsNodes().isEmpty()}
                }else{
                    click(text("سفارش‌ها"));click(hasTestTag("order_card_"+phone))
                    click(text("گرفتن مسئولیت اجرا"));find(text("مسئول اجرا: شما"))
                    write(hasTestTag("execution_reference"),"STAGE-"+phase)
                    if(phase=="finish")click(hasTestTag("admin_complete_order_button"))
                    else {click(text("لغو سفارش و برگشت وجه"));click(text("تأیید لغو و برگشت"))}
                    find(hasText("وضعیت نهایی",substring=true))
                }
            }
            "continueCharge" -> {
                find(hasTestTag("checkout_recipient_input")).assertTextContains(phone)
                click(hasTestTag("checkout_confirm_button"));find(text("سفارش شما ثبت شد"))
            }
            "resume" -> find(text("سفارش شما ثبت شد"))
            "customerLogout" -> {
                click(text("حساب من"))
                click(text("خروج از حساب مشتری"))
                find(text("ثبت نام با موبایل"))
            }
            "managerLogout" -> click(text("خروج از حساب مدیر"))
        }
    }
}
