package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.R
import com.example.data.repository.BackendMode
import com.example.domain.model.AfghanPhoneUtils
import com.example.domain.model.validPersonalPassword
import com.example.domain.model.Currency
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography
import com.example.ui.theme.JahanFontFamily

@Composable
fun SplashScreen() {
    Box(Modifier.fillMaxSize().background(ArianaColors.Background).testTag("splash_screen")) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            ArianaLogoMark(size = 96.dp, modifier = Modifier.testTag("splash_logo"))
            Spacer(Modifier.height(12.dp))
            Text("جهان نت",fontFamily = com.example.ui.theme.JahanFontFamily,fontWeight = FontWeight.Bold,fontSize = 28.sp,color = ArianaColors.TextPrimary)
            Text("خدمات دیجیتالی",style = ArianaTypography.Secondary)
        }
        LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp).width(140.dp).height(4.dp)
            .clip(RoundedCornerShape(4.dp)).testTag("splash_loading_indicator"),color = ArianaColors.PrimaryBlue,trackColor = ArianaColors.PrimaryBlueSoft)
    }
}

@Composable
fun LoginScreen(
    backendMode: BackendMode,
    isOnline: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    infoMessage: String?,
    onLogin: (String, String, UserRole) -> Unit,
    onQuickDemoLogin: (UserRole) -> Unit,
    onRecoverAccount: (String) -> Unit,
    onRedeemAdminCode: (String, String) -> Unit = { _, _ -> },
    onNavigateToRegister: () -> Unit,
    onClearMessages: () -> Unit,
    privateManagerOnboarding: Boolean = false,
    onGoogleSignIn: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    var manager by rememberSaveable { mutableStateOf(false) }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var identifierError by remember { mutableStateOf<String?>(null) }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var showAdminCodeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(ArianaColors.Surface)
            .statusBarsPadding().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ReferenceTop("ورود", back = onBack, home = null)
        Column(
            modifier = Modifier.weight(1f).widthIn(max = 520.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArianaLogoMark(size = 64.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "جهان نت",
                fontFamily = JahanFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = ArianaColors.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(text = "ورود به حساب", style = ArianaTypography.ScreenTitle)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (manager) "نام کاربری یا ایمیل و رمز شخصی مدیر را وارد کنید." else "شماره موبایل و رمز شخصی خود را وارد کنید.",
                style = ArianaTypography.Secondary,
                textAlign = TextAlign.Center
            )

            if (!isOnline) {
                Spacer(Modifier.height(12.dp))
                OfflineIndicator(lastSyncEpochMs = 0L)
            }

            Spacer(Modifier.height(20.dp))

            if (!manager && onGoogleSignIn != null) {
                Action("Sign in with Google", onGoogleSignIn.takeIf { isOnline && !isLoading },
                    Modifier.fillMaxWidth().testTag("customer_google_sign_in"), fill = Color.White,
                    ink = ActionBlue, outline = ActionBlue, icon = R.drawable.af_google)
                Spacer(Modifier.height(12.dp))
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArianaSpacing.LargeCardRadius),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    SegmentedControl(listOf("مشتری", "مدیر"), if (manager) 1 else 0, { index ->
                        if (!isLoading && manager != (index == 1)) {
                            manager = index == 1
                            identifier = ""
                            password = ""
                            identifierError = null
                            onClearMessages()
                        }
                    })
                    Spacer(Modifier.height(16.dp))
                    AppTextField(
                        value = identifier,
                        onValueChange = {
                            if (isLoading) return@AppTextField
                            identifier = it
                            identifierError = null
                            onClearMessages()
                        },
                        label = if (manager) "نام کاربری یا ایمیل مدیر" else "شماره موبایل",
                        placeholder = if (manager) "نام کاربری یا ایمیل" else "0791234567",
                        leadingIcon = if (manager) Icons.Outlined.Person else Icons.Outlined.PhoneAndroid,
                        keyboardType = if (manager) KeyboardType.Email else KeyboardType.Phone,
                        errorText = identifierError,
                        testTag = "login_identifier_input"
                    )
                    Spacer(Modifier.height(14.dp))
                    AppTextField(
                        value = password,
                        onValueChange = {
                            if (isLoading) return@AppTextField
                            password = it
                            onClearMessages()
                        },
                        label = "رمز عبور",
                        placeholder = "رمز عبور خود را وارد کنید",
                        leadingIcon = Icons.Outlined.Lock,
                        isPassword = true,
                        testTag = "login_password_input"
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "بازیابی حساب؟",
                            style = ArianaTypography.BodyMedium.copy(
                                color = ArianaColors.PrimaryBlue,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier
                                .clickable { showRecoveryDialog = true }
                                .padding(vertical = 4.dp)
                        )
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        ErrorState(message = errorMessage)
                    }
                    if (!infoMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ArianaColors.SuccessSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = infoMessage,
                                style = ArianaTypography.Secondary.copy(color = ArianaColors.Success),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = "ورود به حساب",
                        isLoading = isLoading,
                        enabled = isOnline && identifier.isNotBlank() && password.isNotEmpty(),
                        onClick = {
                            val role = if (manager) UserRole.ADMIN else UserRole.CUSTOMER
                            val normalized = if (manager) AfghanPhoneUtils.tryNormalizeManagerLogin(identifier)
                                else AfghanPhoneUtils.tryNormalizeToE164(identifier)
                            if (normalized == null) {
                                identifierError = if (manager) "نام کاربری یا ایمیل معتبر مدیر را وارد کنید."
                                    else "شمارهٔ موبایل افغانستان را وارد کنید؛ مانند 0791234567 یا +93791234567."
                            } else {
                                identifierError = null
                                onLogin(normalized, password, role)
                            }
                        },
                        testTag = "login_submit_button"
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            if (!manager && onGoogleSignIn == null) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(text = "حساب کاربری ندارید؟ ", style = ArianaTypography.Body.copy(color = ArianaColors.TextSecondary))
                Text(
                    text = "ایجاد حساب جدید",
                    style = ArianaTypography.BodyMedium.copy(
                        color = ArianaColors.PrimaryBlue,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier
                        .clickable(onClick = onNavigateToRegister)
                        .padding(4.dp)
                        .testTag("go_to_register_button")
                )
            }

            // Sandbox preview helper (never displayed when live Supabase is connected)
            if (com.example.BuildConfig.DEBUG && backendMode == BackendMode.LocalSandbox) {
                Spacer(Modifier.height(22.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = ArianaColors.PrimaryBlueSoft.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, ArianaColors.PrimaryBlue.copy(alpha = 0.25f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "محیط آزمایشی مستقل (Local Sandbox)",
                            style = ArianaTypography.CardTitle.copy(color = ArianaColors.PrimaryDarkBlue)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "کلیدهای Supabase هنوز در BuildConfig تنظیم نشده‌اند. برای بررسی تمام امکانات مشتری و مدیر می‌توانید با حساب‌های آزمایشی وارد شوید:",
                            style = ArianaTypography.Caption.copy(color = ArianaColors.TextSecondary)
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onQuickDemoLogin(UserRole.CUSTOMER) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("demo_customer_login")
                            ) {
                                Text("ورود مشتری (علی)", style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryDarkBlue, fontWeight = FontWeight.Bold))
                            }
                            OutlinedButton(
                                onClick = { onQuickDemoLogin(UserRole.ADMIN) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("demo_admin_login")
                            ) {
                                Text("ورود مدیر سیستم", style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryDarkBlue, fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showRecoveryDialog = false },
            containerColor = ArianaColors.Surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("بازیابی حساب", style = ArianaTypography.ScreenTitle) },
            text = {
                if (privateManagerOnboarding) Text(
                    "برای بازیابی، هویت و مالکیت شماره را نزد مدیر تأیید کنید. پس از دریافت کد، رمز جدید را خودتان تعیین کنید.",
                    style = ArianaTypography.Secondary
                ) else AppTextField(
                    value = recoveryInput,
                    onValueChange = { recoveryInput = it },
                    label = "شماره موبایل یا ایمیل ثبت‌شده",
                    placeholder = "0700123456"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (privateManagerOnboarding) showAdminCodeDialog = true
                        else onRecoverAccount(recoveryInput)
                        showRecoveryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ArianaColors.PrimaryBlue)
                ) {
                    Text(if (privateManagerOnboarding) "کد مدیر دارم" else "ارسال درخواست", color = Color.White)
                }
            },
            dismissButton = {
                if (backendMode == BackendMode.LiveSupabase && !privateManagerOnboarding) {
                    TextButton(onClick = {
                        showRecoveryDialog = false
                        showAdminCodeDialog = true
                    }) { Text("کد مدیر دارم") }
                } else {
                    TextButton(onClick = { showRecoveryDialog = false }) { Text("بستن") }
                }
            }
        )
    }

    if (showAdminCodeDialog) ManagerCodeDialog(isLoading, onRedeemAdminCode) { showAdminCodeDialog = false }
}

@Composable
private fun ManagerCodeDialog(isLoading: Boolean, onRedeem: (String, String) -> Unit, onDismiss: () -> Unit) {
        var code by remember { mutableStateOf("") }
        var newPassword by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = ArianaColors.Surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("فعال‌سازی با کد مدیر", style = ArianaTypography.ScreenTitle) },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            text = {
                Column {
                    AppTextField(value = code, onValueChange = { code = it.filterNot(Char::isWhitespace).take(64) },
                        label = "کد یک‌بارمصرف مدیر", placeholder = "", isPassword = true, testTag = "manager_activation_code")
                    AppTextField(value = newPassword, onValueChange = { newPassword = it },
                        label = "رمز جدید", placeholder = "حداقل ۶ کاراکتر", isPassword = true, testTag = "manager_activation_password")
                }
            },
            confirmButton = {
                Button(
                    enabled = !isLoading && code.matches(Regex("[0-9a-fA-F]{64}")) && com.example.domain.model.validPersonalPassword(newPassword),
                    onClick = { onRedeem(code, newPassword); onDismiss() },
                    colors = ButtonDefaults.buttonColors(containerColor = ArianaColors.PrimaryBlue)
                ) { Text("ثبت رمز", color = Color.White) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
        )
}

@Composable
fun RegisterScreen(
    isLoading: Boolean,
    errorMessage: String?,
    infoMessage: String? = null,
    pendingOtpPhone: String? = null,
    smsUnavailablePhone: String? = null,
    onRegister: (String, String, String, Currency) -> Unit,
    onVerifyOtp: (String, String) -> Unit = { _, _ -> },
    onResendOtp: (String) -> Unit = {},
    onRequestAdminProvisioning: (String, String, Currency, String) -> Unit = { _, _, _, _ -> },
    onDismissAuthPrompts: () -> Unit = {},
    onBack: () -> Unit,
    assistedRegistration: Boolean = false,
    privateManagerOnboarding: Boolean = false,
    onRedeemManagerCode: (String, String) -> Unit = { _, _ -> },
) {
    var fullName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var selectedCurrency by remember { mutableStateOf(Currency.AFN) }
    var acceptedTerms by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var otpCode by remember(pendingOtpPhone) { mutableStateOf("") }
    var showManualProvisionDialog by remember(smsUnavailablePhone) { mutableStateOf(smsUnavailablePhone != null) }
    var provisionNote by remember { mutableStateOf("") }
    var showPrivateCode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp)
    ) {
        AppHeader(title = "ایجاد حساب", showBack = true, onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ArianaSpacing.LargeCardRadius),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    if (privateManagerOnboarding) {
                        Text("برای ایجاد حساب، هویت، شماره و واحد پول دلخواه خود را نزد مدیر تأیید کنید. سپس کد یک‌بارمصرف را این‌جا وارد کنید و رمز خود را تعیین کنید.", style = ArianaTypography.Secondary)
                        errorMessage?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(8.dp)); ErrorState(message = it) }
                        infoMessage?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(8.dp)); Text(it, style = ArianaTypography.Secondary) }
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(text = "کد مدیر دارم", isLoading = isLoading,
                            onClick = { showPrivateCode = true }, testTag = "register_manager_code_button")
                        return@Column
                    }
                    AppTextField(
                        value = fullName,
                        onValueChange = { fullName = it; localError = null },
                        label = "نام کامل",
                        placeholder = "مثال: علی احمد",
                        leadingIcon = Icons.Outlined.Person,
                        testTag = "register_name_input"
                    )
                    Spacer(Modifier.height(14.dp))
                    AppTextField(
                        value = phone,
                        onValueChange = { phone = it; localError = null },
                        label = "شماره موبایل",
                        placeholder = "0700123456 یا +93700123456",
                        leadingIcon = Icons.Outlined.PhoneAndroid,
                        keyboardType = KeyboardType.Phone,
                        testTag = "register_phone_input"
                    )
                    Spacer(Modifier.height(14.dp))
                    if (assistedRegistration) {
                        Text(
                            text = "پس از بررسی هویت، مدیر کد فعال‌سازی را خصوصی به شما می‌رساند. در صفحهٔ ورود، «بازیابی حساب» و سپس «کد مدیر دارم» را انتخاب کنید و رمز خود را تعیین کنید.",
                            style = ArianaTypography.Secondary
                        )
                    } else {
                        AppTextField(
                            value = password,
                            onValueChange = { password = it; localError = null },
                            label = "رمز عبور",
                            placeholder = "حداقل ۶ کاراکتر",
                            leadingIcon = Icons.Outlined.Lock,
                            isPassword = true,
                            testTag = "register_password_input"
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("انتخاب واحد پولی حساب", style = ArianaTypography.CardTitle)
                    Spacer(Modifier.height(8.dp))
                    CurrencySelector(
                        selectedCurrency = selectedCurrency,
                        onSelect = { selectedCurrency = it }
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { acceptedTerms = !acceptedTerms }
                    ) {
                        Checkbox(
                            checked = acceptedTerms,
                            modifier = Modifier.testTag("register_terms"),
                            onCheckedChange = { acceptedTerms = it },
                            colors = CheckboxDefaults.colors(checkedColor = ArianaColors.PrimaryBlue)
                        )
                        Text(
                            text = "قوانین و شرایط استفاده از جهان نت را می‌پذیرم",
                            style = ArianaTypography.Secondary.copy(color = ArianaColors.TextPrimary)
                        )
                    }

                    val displayedError = localError ?: errorMessage
                    if (!displayedError.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        ErrorState(message = displayedError)
                    }
                    if (!infoMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ArianaColors.SuccessSoft,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = infoMessage,
                                style = ArianaTypography.Secondary.copy(color = ArianaColors.Success),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = if (assistedRegistration) "ارسال درخواست ایجاد حساب" else "ایجاد حساب",
                        isLoading = isLoading,
                        onClick = {
                            val normalized = AfghanPhoneUtils.tryNormalizeToE164(phone)
                            when {
                                !acceptedTerms -> localError = "لطفاً قوانین استفاده را تایید کنید."
                                fullName.trim().length < 2 -> localError = "نام کامل را وارد کنید."
                                normalized == null -> localError = "شمارهٔ موبایل معتبر افغانستان را وارد کنید."
                                !assistedRegistration && !validPersonalPassword(password) ->
                                    localError = "رمز باید حداقل ۶ نویسه و حداکثر ۷۲ بایت باشد."
                                assistedRegistration -> {
                                    localError = null
                                    onRequestAdminProvisioning(normalized, fullName.trim(), selectedCurrency, "")
                                }
                                else -> {
                                    localError = null
                                    onRegister(fullName.trim(), normalized, password, selectedCurrency)
                                }
                            }
                        },
                        testTag = "register_submit_button"
                    )

                    if (!assistedRegistration) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "کد پیامک دریافت نکردید؟ درخواست تایید مدیر",
                                style = ArianaTypography.Caption.copy(
                                    color = ArianaColors.PrimaryBlue,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                modifier = Modifier
                                    .clickable { showManualProvisionDialog = true }
                                    .padding(vertical = 4.dp)
                                    .testTag("register_admin_provision_link")
                            )
                        }
                    }
                }
            }
        }
    }

    if (privateManagerOnboarding && showPrivateCode) {
        ManagerCodeDialog(isLoading, onRedeemManagerCode) { showPrivateCode = false }
    }

    if (!assistedRegistration && !privateManagerOnboarding && pendingOtpPhone != null) {
        AlertDialog(
            onDismissRequest = onDismissAuthPrompts,
            containerColor = ArianaColors.Surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("تایید شماره موبایل", style = ArianaTypography.ScreenTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "کد تایید ارسال‌شده به شماره $pendingOtpPhone را وارد کنید:",
                        style = ArianaTypography.Secondary
                    )
                    AppTextField(
                        value = otpCode,
                        onValueChange = { otpCode = it },
                        label = "کد تایید (OTP)",
                        placeholder = "123456",
                        keyboardType = KeyboardType.Number,
                        testTag = "register_otp_input"
                    )
                    Text(
                        text = "ارسال مجدد کد تایید",
                        style = ArianaTypography.Caption.copy(
                            color = ArianaColors.PrimaryBlue,
                            fontWeight = FontWeight.SemiBold
                        ),
                        modifier = Modifier
                            .clickable { onResendOtp(pendingOtpPhone) }
                            .padding(vertical = 2.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onVerifyOtp(pendingOtpPhone, otpCode) },
                    enabled = !isLoading && otpCode.trim().length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = ArianaColors.PrimaryBlue)
                ) {
                    Text("تایید کد", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAuthPrompts) {
                    Text("انصراف")
                }
            }
        )
    }

    if (!assistedRegistration && showManualProvisionDialog) {
        val targetPhone = smsUnavailablePhone ?: phone
        AlertDialog(
            onDismissRequest = {
                showManualProvisionDialog = false
                onDismissAuthPrompts()
            },
            containerColor = ArianaColors.Surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("ثبت‌نام با تایید مدیر", style = ArianaTypography.ScreenTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "در صورت غیرفعال بودن سرویس پیامک، مدیر سیستم پس از تایید هویت حساب شما را به صورت امن و با همین واحد پولی فعال می‌سازد.",
                        style = ArianaTypography.Secondary
                    )
                    if (targetPhone.isBlank()) {
                        AppTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = "شماره موبایل",
                            placeholder = "0700123456",
                            keyboardType = KeyboardType.Phone
                        )
                    } else {
                        Text(
                            text = "شماره موبایل: $targetPhone • ارز: ${selectedCurrency.persianName}",
                            style = ArianaTypography.BodyMedium.copy(color = ArianaColors.PrimaryDarkBlue)
                        )
                    }
                    AppTextField(
                        value = provisionNote,
                        onValueChange = { provisionNote = it },
                        label = "توضیحات یا روش تماس (اختیاری)",
                        placeholder = "مثال: تماس تلفنی یا مراجعه به دفتر کابل"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showManualProvisionDialog = false
                        onRequestAdminProvisioning(
                            targetPhone,
                            fullName,
                            selectedCurrency,
                            provisionNote
                        )
                    },
                    enabled = !isLoading && targetPhone.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ArianaColors.PrimaryBlue)
                ) {
                    Text("ارسال درخواست", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showManualProvisionDialog = false
                        onDismissAuthPrompts()
                    }
                ) {
                    Text("بستن")
                }
            }
        )
    }
}

@Composable
fun CurrencySelectionScreen(
    user: UserProfile,
    isLoading: Boolean,
    errorMessage: String?,
    onConfirmCurrency: (Currency) -> Unit
) {
    var selectedCode by rememberSaveable(user.id) { mutableStateOf<String?>(null) }
    val selected = Currency.entries.firstOrNull { it.code == selectedCode }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Spacer(Modifier.height(16.dp))
            ArianaLogoMark(size = 44.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "واحد پولی حساب خود را انتخاب کنید",
                style = ArianaTypography.DisplayHero.copy(fontSize = 23.sp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "پس از انتخاب، تمام موجودی، قیمت‌ها، شارژ حساب و سفارشات شما به همین واحد پولی نمایش داده و محاسبه می‌شوند.",
                style = ArianaTypography.Body.copy(color = ArianaColors.TextSecondary)
            )
            Spacer(Modifier.height(22.dp))
            CurrencySelector(selectedCurrency = selected, onSelect = { selectedCode = it.code })
            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                ErrorState(message = errorMessage)
            }
        }

        PrimaryButton(
            text = "تأیید و ادامه",
            isLoading = isLoading,
            enabled = selected != null,
            onClick = { selected?.let(onConfirmCurrency) },
            testTag = "confirm_currency_button"
        )
    }
}
