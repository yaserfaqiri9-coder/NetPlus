package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.repository.BackendMode
import com.example.domain.model.UserRole
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography

@Composable
fun NotificationsScreen(
    state: ArianaAppUiState,
    onBack: () -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit
) {
    val owner=(state.authState as? AuthUiState.Authenticated)?.user?.id.orEmpty()
    val page=rememberBusinessWindow(state,Pair("notifications",owner),state.notifications){source,cursor->source.notifications(mapOf("user_id" to owner),cursor)}
    Page("اعلان‌ها", onBack) {
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        if (page.rows.isEmpty() && !page.loading && page.error == null)
            CustomerEmpty("اعلانی ندارید", "خبرهای سفارش و شارژ حساب اینجا نمایش داده می‌شوند.", Icons.Outlined.Notifications)
        page.rows.filter { it.userId == owner }.forEach { item ->
            key(item.id) {
                var expanded by remember { mutableStateOf(false) }
                Paper(Modifier.padding(bottom = 9.dp).clickable {
                    expanded = !expanded
                    if (!item.isRead && state.isOnline && !state.actionInProgress) onMarkRead(item.id)
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!item.isRead) Spacer(Modifier.padding(end = 4.dp).size(4.dp).background(LinkBlue,CircleShape))
                        Column {
                            if (item.title.isNotBlank()) CustomerLabel(item.title)
                            if (item.body.isNotBlank() && item.body != item.title) CustomerLabel(item.body)
                            if (expanded) CustomerLabel(formatPersianDateTime(item.createdAtEpochMs), size = 12)
                        }
                    }
                }
            }
        }
        CustomerPageControls(page)
        if (state.isOnline && (page.rows.any { !it.isRead } || page.next != null || page.page > 0))
            TextButton(onClick = onMarkAllRead, enabled = !state.actionInProgress) { CustomerLabel("خواندن همه", color = LinkBlue) }
    }
}

@Composable
fun ProfileScreen(
    state: ArianaAppUiState,
    onOpenNotifications: () -> Unit,
    onOpenSettings: (String) -> Unit,
    onOpenAdminPanel: () -> Unit,
    onToggleOfflineSim: (Boolean) -> Unit,
    onLogout: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user ?: return
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var details by androidx.compose.runtime.saveable.rememberSaveable(user.id) { mutableStateOf(false) }
    if (user.role == UserRole.CUSTOMER && !details) {
        Page("حساب کاربری", onBack) {
            Paper {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    CustomerAvatar(user)
                    CustomerLabel(user.fullName, Modifier.padding(start = 9.dp), bold = true)
                }
                InfoLine("وضعیت حساب", if (user.isActive) "فعال" else "غیرفعال", inline = true)
                InfoLine("ارز حساب", user.currency.code, inline = true)
            }
            TextButton(onClick = { details = true }) { CustomerLabel("ویرایش مشخصات و تنظیمات امنیتی", color = LinkBlue) }
        }
        return
    }
    androidx.activity.compose.BackHandler(details) { details = false }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .safeDrawingPadding()
    ) {
        CustomerHeader("حساب کاربری", if (details) ({ details = false }) else onBack)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        CustomerGroup {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ProfileAvatar(fullName = user.fullName, size = 52.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(user.fullName, style = ArianaTypography.SectionHeading, color = CustomerInk)
                    val contact = user.phone.ifBlank { user.email }
                    if (contact.isNotBlank()) Text(contact, style = ArianaTypography.Secondary.copy(textDirection = TextDirection.Ltr))
                    Text("ارز حساب  ·  " + user.currency.persianName, style = ArianaTypography.Caption, color = CustomerBlue)
                }
            }
        }
        // Admin entry (strictly only for verified ADMIN role)
        if (user.role == UserRole.ADMIN) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenAdminPanel)
                    .testTag("open_admin_panel_button"),
                shape = RoundedCornerShape(18.dp),
                color = ArianaColors.PrimaryBlue
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("ورود به پنل مدیریت جهان نت", style = ArianaTypography.CardTitle.copy(color = Color.White))
                            Text("مدیریت سفارش‌ها، شارژ حساب کاربران، محصولات و گزارش‌ها", style = ArianaTypography.Caption.copy(color = Color.White.copy(alpha = 0.85f)))
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = Color.White)
                }
            }
        }

        CustomerGroup {
            CustomerRowLink("معلومات حساب", Icons.Outlined.PersonOutline) { onOpenSettings("account") }
            HorizontalDivider(color = ArianaColors.Divider)
            CustomerRowLink("تغییر رمز عبور", Icons.Outlined.Lock) { onOpenSettings("security") }
            HorizontalDivider(color = ArianaColors.Divider)
            CustomerRowLink("زبان و دریافت اعلان", Icons.Outlined.Tune) { onOpenSettings("language") }
            HorizontalDivider(color = ArianaColors.Divider)
            CustomerRowLink("اعلان‌ها", Icons.Outlined.Notifications, onClick = onOpenNotifications)
        }
        CustomerGroup {
            CustomerRowLink("پشتیبانی", Icons.Outlined.HeadsetMic) { onOpenSettings("support") }
            HorizontalDivider(color = ArianaColors.Divider)
            CustomerRowLink("درباره جهان نت", Icons.Outlined.Info, "قوانین و حریم خصوصی") { onOpenSettings("about") }
        }

        // Environment & QA Offline Toggle Card
        if (com.example.BuildConfig.DEBUG && state.backendMode == BackendMode.LocalSandbox) Surface(
            shape = RoundedCornerShape(16.dp),
            color = ArianaColors.Surface,
            border = BorderStroke(1.dp, ArianaColors.Border)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("شبیه‌سازی حالت آفلاین", style = ArianaTypography.CardTitle)
                        Text("برای آزمایش مسدودسازی عملیات مالی بدون اینترنت", style = ArianaTypography.Caption)
                    }
                    Switch(
                        checked = state.localPrefs.simulatedOffline,
                        onCheckedChange = onToggleOfflineSim
                    )
                }
                HorizontalDivider(color = ArianaColors.Divider)
                Text(
                    text = if (state.backendMode == BackendMode.LiveSupabase) {
                        "اتصال فعال: Supabase PostgreSQL"
                    } else {
                        "حالت پیش‌نمایش محلی (Sandbox) — آماده اتصال به Supabase"
                    },
                    style = ArianaTypography.Caption.copy(color = ArianaColors.TextSecondary)
                )
            }
        }

        SecondaryButton(
            text = "خروج از حساب",
            tint = ArianaColors.Error,
            onClick = { showLogoutConfirm = true }
        )

        Spacer(Modifier.height(12.dp))
    }

    }

    if (showLogoutConfirm) {
        ConfirmationDialog(
            title = "خروج از حساب",
            message = "آیا مطمئن هستید که می‌خواهید از حساب خود خارج شوید؟",
            confirmText = "خروج",
            isDestructive = true,
            onConfirm = {
                showLogoutConfirm = false
                onLogout()
            },
            onDismiss = { showLogoutConfirm = false }
        )
    }
}

@Composable
fun SettingsAndSupportScreen(
    state: ArianaAppUiState,
    initialSection: String,
    onBack: () -> Unit,
    onUpdateProfile: (String, String) -> Unit,
    onChangePassword: (String, String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onToggleNotifications: (Boolean) -> Unit
) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user ?: return
    val hosted = state.backendMode == BackendMode.LiveSupabase
    val title = when (initialSection) {
        "account" -> "معلومات حساب"
        "security" -> "تغییر رمز عبور"
        "language" -> "زبان و دریافت اعلان"
        "about" -> "درباره جهان نت"
        else -> "پشتیبانی"
    }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding().imePadding()) {
        CustomerHeader(title, onBack)
        key(user.id, initialSection) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (initialSection == "account" || initialSection == "security") {
                    if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
                    if (!state.actionMessage.isNullOrBlank()) Text(state.actionMessage, color = ArianaColors.Success, style = ArianaTypography.BodyMedium)
                    if (!state.actionError.isNullOrBlank()) ErrorState(state.actionError)
                }
                when (initialSection) {
                    "account" -> {
                        var fullName by remember(user.fullName) { mutableStateOf(user.fullName) }
                        var phone by remember(user.phone) { mutableStateOf(user.phone) }
                        AccountSection {
                            AppTextField(fullName, { fullName = it }, "نام کامل", testTag = "profile_name")
                            AppTextField(phone, { phone = it }, if (hosted) "شماره تماس (اختیاری)" else "شماره موبایل",
                                keyboardType = KeyboardType.Phone, testTag = "profile_phone")
                            if (hosted) Text("تغییر شماره تماس، شمارهٔ ورود شما را تغییر نمی‌دهد.", style = ArianaTypography.Caption)
                        }
                        PrimaryButton("ذخیره مشخصات", { onUpdateProfile(fullName.trim(), phone.trim()) },
                            enabled = state.isOnline && fullName.trim().length >= 2 && (hosted || phone.isNotBlank()),
                            isLoading = state.actionInProgress)
                        SelectionContainer { Text("شناسه حساب  ·  " + user.id.take(10), style = ArianaTypography.Caption) }
                    }
                    "security" -> {
                        var current by remember { mutableStateOf("") }
                        var next by remember { mutableStateOf("") }
                        var confirm by remember { mutableStateOf("") }
                        val minimum = if (hosted) 12 else 6
                        val tooLong = hosted && next.toByteArray(Charsets.UTF_8).size > 72
                        val differs = confirm.isNotEmpty() && next != confirm
                        LaunchedEffect(state.actionMessage) {
                            if (!state.actionMessage.isNullOrBlank()) { current = ""; next = ""; confirm = "" }
                        }
                        AccountSection {
                            AppTextField(current, { current = it }, "رمز فعلی", isPassword = true,
                                keyboardType = KeyboardType.Password, testTag = "customer_current_password")
                            AppTextField(next, { next = it }, "رمز جدید", isPassword = true,
                                keyboardType = KeyboardType.Password, testTag = "customer_next_password",
                                errorText = when {
                                    tooLong -> "رمز طولانی است. آن را کوتاه‌تر کنید."
                                    next.isNotEmpty() && current == next -> "رمز تازه باید با رمز فعلی فرق داشته باشد."
                                    else -> null
                                })
                            Text("رمز جدید حداقل $minimum نویسه داشته باشد.", style = ArianaTypography.Caption)
                            AppTextField(confirm, { confirm = it }, "تکرار رمز جدید", isPassword = true,
                                keyboardType = KeyboardType.Password, testTag = "customer_confirm_password",
                                errorText = if (differs) "تکرار رمز با رمز جدید یکسان نیست." else null)
                        }
                        PrimaryButton("ذخیره رمز جدید", { onChangePassword(current, next) },
                            enabled = state.isOnline && current.isNotBlank() && next.length >= minimum &&
                                !tooLong && current != next && confirm == next, isLoading = state.actionInProgress,
                            testTag = "customer_save_password")
                    }
                    "language" -> {
                        Text("زبان دلخواه", style = ArianaTypography.SectionHeading)
                        CustomerGroup {
                            listOf("dari" to "دری", "ps" to "پشتو (در حال آماده‌سازی)", "en" to "English").forEach { (code, label) ->
                                val selected = state.localPrefs.selectedLanguage == code
                                Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = { onSelectLanguage(code) })
                                    .heightIn(min = 54.dp).padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    RadioButton(selected, null, colors = RadioButtonDefaults.colors(selectedColor = CustomerBlue))
                                    Text(label, style = ArianaTypography.BodyMedium)
                                }
                            }
                        }
                        CustomerGroup {
                            Row(Modifier.fillMaxWidth().toggleable(state.localPrefs.notificationsEnabled, role = Role.Switch, onValueChange = onToggleNotifications)
                                .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("دریافت پیام‌ها و اعلان‌های سفارش", Modifier.weight(1f), style = ArianaTypography.BodyMedium)
                                Switch(checked = state.localPrefs.notificationsEnabled, onCheckedChange = null)
                            }
                        }
                        val notificationContext=androidx.compose.ui.platform.LocalContext.current
                        TextButton(onClick={com.example.OrderAlerts.openSettings(notificationContext)}) {
                            Text("فعال‌کردن صدای اعلان")
                        }
                    }
                    "about" -> {
                        Text("جهان نت  ·  نسخه ${com.example.BuildConfig.VERSION_NAME}", style = ArianaTypography.SectionHeading)
                        AccountSection {
                            Text("شرایط استفاده", style = ArianaTypography.CardTitle)
                            Text(state.settings.termsText, style = ArianaTypography.Secondary)
                        }
                        AccountSection {
                            Text("حریم خصوصی", style = ArianaTypography.CardTitle)
                            Text(state.settings.privacyText, style = ArianaTypography.Secondary)
                        }
                        NovatechCredit(expanded = true)
                    }
                    else -> {
                        val contacts = listOf("شماره تماس" to state.settings.supportPhone,
                            "تلگرام" to state.settings.supportTelegram, "ایمیل" to state.settings.supportEmail)
                            .filter { it.second.isNotBlank() }
                        if (contacts.isEmpty()) CustomerEmpty("راه تماس ثبت نشده است", "کمی بعد دوباره بررسی کنید.", Icons.Outlined.HeadsetMic)
                        else {
                            Text("برای کاپی کردن شماره یا آدرس، آن را لمس کنید و نگه دارید.", style = ArianaTypography.Secondary)
                            AccountSection {
                                contacts.forEachIndexed { index, (label, value) ->
                                    if (index != 0) HorizontalDivider(color = ArianaColors.Divider)
                                    Text(label, style = ArianaTypography.Caption)
                                    SelectionContainer {
                                        Text(value, style = ArianaTypography.BodyMedium.copy(textDirection = TextDirection.Ltr), color = CustomerBlue)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountSection(content: @Composable ColumnScope.() -> Unit) {
    CustomerGroup {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
