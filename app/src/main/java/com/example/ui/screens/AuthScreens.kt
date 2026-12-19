package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.selectable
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
            Image(painterResource(R.drawable.jahan_orbit), androidx.compose.ui.res.stringResource(com.example.R.string.app_name), Modifier.size(88.dp).clip(RoundedCornerShape(22.dp)).testTag("splash_logo"), contentScale = ContentScale.Fit)
            Spacer(Modifier.height(12.dp))
            Text(androidx.compose.ui.res.stringResource(com.example.R.string.app_name),fontFamily = com.example.ui.theme.JahanFontFamily,fontWeight = FontWeight.Bold,fontSize = 28.sp,color = ArianaColors.TextPrimary)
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
    onLogin: (String, String) -> Unit,
    onQuickDemoLogin: (UserRole) -> Unit,
    onRecoverAccount: (String) -> Unit,
    onRedeemAdminCode: (String, String) -> Unit = { _, _ -> },
    onNavigateToRegister: () -> Unit,
    onClearMessages: () -> Unit,
    privateManagerOnboarding: Boolean = false,
    onGoogleSignIn: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var showAdminCodeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CustomerHeader("ورود به حساب", onBack)
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.jahan_orbit), androidx.compose.ui.res.stringResource(com.example.R.string.app_name),
            Modifier.size(66.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit)
        Spacer(Modifier.height(20.dp))
        if (!isOnline) {
            Text("برای ورود به اینترنت وصل شوید.", style = ArianaTypography.BodyMedium, color = ArianaColors.Error)
            Spacer(Modifier.height(12.dp))
        }
        if (onGoogleSignIn != null) {
            PrimaryButton(
                text = "ادامه با گوگل",
                enabled = isOnline,
                isLoading = isLoading,
                onClick = { if (isOnline) onGoogleSignIn() },
                testTag = "customer_google_sign_in"
            )
            Spacer(Modifier.height(12.dp))
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = JahanStyle.CardShape,
            shadowElevation = JahanStyle.CardElevation,
            color = ArianaColors.Surface,
            border = BorderStroke(1.dp, ArianaColors.Border)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                AppTextField(
                    value = identifier,
                    onValueChange = {
                        identifier = it
                        onClearMessages()
                    },
                    label = "شماره موبایل یا ایمیل",
                    placeholder = "",
                    leadingIcon = Icons.Outlined.PhoneAndroid,
                    keyboardType = KeyboardType.Email,
                    testTag = "login_identifier_input"
                )
                Spacer(Modifier.height(14.dp))
                AppTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        onClearMessages()
                    },
                    label = "رمز عبور",
                    keyboardType = KeyboardType.Password,
                    leadingIcon = Icons.Outlined.Lock,
                    isPassword = true,
                    testTag = "login_password_input"
                )

                Spacer(Modifier.height(8.dp))
                TextButton(enabled = !isLoading, onClick = {
                    recoveryInput = identifier.trim()
                    showRecoveryDialog = true
                }, modifier = Modifier.align(Alignment.End)) {
                    Text("بازیابی حساب؟", color = CustomerBlue)
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    ErrorState(message = errorMessage)
                }
                if (!infoMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = JahanStyle.ControlShape,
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
                    enabled = (isOnline || backendMode == BackendMode.LocalSandbox) && identifier.isNotBlank() && password.isNotEmpty(),
                    onClick = { onLogin(identifier.trim(), password) },
                    testTag = "login_submit_button"
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        if (onGoogleSignIn == null) TextButton(
            onClick = onNavigateToRegister,
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth().testTag("go_to_register_button")
        ) { Text("ایجاد حساب جدید", color = CustomerBlue) }

        // Sandbox preview helper (never displayed when live Supabase is connected)
        if (com.example.BuildConfig.DEBUG && backendMode == BackendMode.LocalSandbox) {
            Spacer(Modifier.height(22.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = JahanStyle.CardShape,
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
                            shape = JahanStyle.ControlShape,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("demo_customer_login")
                        ) {
                            Text("ورود مشتری (علی)", style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryDarkBlue, fontWeight = FontWeight.Bold))
                        }
                        OutlinedButton(
                            onClick = { onQuickDemoLogin(UserRole.ADMIN) },
                            shape = JahanStyle.ControlShape,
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
            shape = JahanStyle.DialogShape,
            title = { Text("بازیابی حساب", style = ArianaTypography.ScreenTitle) },
            text = {
                if (privateManagerOnboarding) Text(
                    "برای بازیابی، هویت و مالکیت شماره را نزد مدیر تأیید کنید. پس از دریافت کد، رمز جدید را خودتان تعیین کنید.",
                    style = ArianaTypography.Secondary
                ) else AppTextField(
                    value = recoveryInput,
                    onValueChange = { recoveryInput = it },
                    label = "شماره موبایل یا ایمیل ثبت‌شده",
                    keyboardType = KeyboardType.Email
                )
            },
            confirmButton = {
                Button(
                    enabled = !isLoading && (privateManagerOnboarding || (isOnline && recoveryInput.isNotBlank())),
                    onClick = {
                        if (privateManagerOnboarding) showAdminCodeDialog = true
                        else onRecoverAccount(recoveryInput.trim())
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
            shape = JahanStyle.DialogShape,
            title = { Text("فعال‌سازی با کد مدیر", style = ArianaTypography.ScreenTitle) },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    AppTextField(value = code, onValueChange = { code = it.filterNot(Char::isWhitespace).take(64) },
                        label = "کد یک‌بارمصرف مدیر", placeholder = "", isPassword = true, testTag = "manager_activation_code")
                    AppTextField(value = newPassword, onValueChange = { newPassword = it },
                        label = "رمز جدید", placeholder = "حداقل ۱۲ کاراکتر", isPassword = true, testTag = "manager_activation_password")
                }
            },
            confirmButton = {
                Button(
                    enabled = !isLoading && code.matches(Regex("[0-9a-fA-F]{64}")) && newPassword.length >= 12,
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
    var acceptedTerms by remember { mutableStateOf(true) }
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
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp)
    ) {
        AppHeader(title = "ایجاد حساب", showBack = true, onBack = onBack)

        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = JahanStyle.CardShape,
            shadowElevation = JahanStyle.CardElevation,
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
                            shape = JahanStyle.ControlShape,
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
                            if (!acceptedTerms) {
                                localError = "لطفاً قوانین استفاده را تایید کنید."
                            } else if (assistedRegistration) {
                                if (fullName.trim().length < 2 || phone.isBlank()) {
                                    localError = "نام کامل و شماره موبایل را وارد کنید."
                                } else {
                                    localError = null
                                    onRequestAdminProvisioning(phone, fullName, selectedCurrency, "")
                                }
                            } else {
                                onRegister(fullName, phone, password, selectedCurrency)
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
            shape = JahanStyle.DialogShape,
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
            shape = JahanStyle.DialogShape,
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
        Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("ارز حساب", style = ArianaTypography.ScreenTitle, color = CustomerInk)
        Text("قیمت‌ها و موجودی کیف پول با این ارز نشان داده می‌شوند.", style = ArianaTypography.Secondary)
        CustomerGroup {
            Currency.entries.forEachIndexed { index, currency ->
                if (index > 0) HorizontalDivider(color = ArianaColors.Divider)
                Row(
                    Modifier.fillMaxWidth().testTag("currency_option_${currency.code}")
                        .selectable(selected == currency, enabled = !isLoading, role = androidx.compose.ui.semantics.Role.RadioButton,
                            onClick = { selectedCode = currency.code })
                        .heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RadioButton(selected == currency, null, enabled = !isLoading, colors = RadioButtonDefaults.colors(selectedColor = CustomerBlue))
                    Text(currency.persianName, Modifier.weight(1f), style = ArianaTypography.BodyMedium, color = CustomerInk)
                    Text(currency.code, style = ArianaTypography.Caption)
                }
            }
        }
        Text("برای تغییر ارز بعداً باید با پشتیبانی تماس بگیرید.", style = ArianaTypography.Caption)
        if (!errorMessage.isNullOrBlank()) ErrorState(message = errorMessage)
        PrimaryButton(
            text = "تأیید و ادامه", isLoading = isLoading, enabled = selected != null && !isLoading,
            onClick = { selected?.let(onConfirmCurrency) }, testTag = "confirm_currency_button"
        )
    }
}
