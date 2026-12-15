package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        AppHeader(
            title = "اعلان‌ها",
            showBack = true,
            onBack = onBack,
            trailingContent = {
                if (page.active || state.notifications.any { !it.isRead }) {
                    TextButton(onClick = onMarkAllRead) {
                        Text("خواندن همه", color = ArianaColors.PrimaryBlue)
                    }
                }
            }
        )

        BusinessPageControls(page)
        if (page.rows.isEmpty() && !page.loading) {
            Box(Modifier.padding(ArianaSpacing.ScreenHorizontal)) {
                EmptyState(
                    title = "اعلانی وجود ندارد",
                    subtitle = "اطلاعیه‌های سفارش‌ها و شارژ حساب اینجا نمایش داده می‌شوند.",
                    icon = Icons.Outlined.Notifications
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(page.rows, key = { it.id },contentType = { "notification" }) { item ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onMarkRead(item.id) },
                        shape = RoundedCornerShape(18.dp),
                        color = if (item.isRead) ArianaColors.Surface else ArianaColors.PrimaryBlueSoft.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, if (item.isRead) ArianaColors.Border else ArianaColors.PrimaryBlue.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (item.isRead) Color.Transparent else ArianaColors.PrimaryBlue)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = ArianaTypography.CardTitle)
                                Spacer(Modifier.height(3.dp))
                                Text(item.body, style = ArianaTypography.Secondary)
                                Spacer(Modifier.height(6.dp))
                                Text(formatPersianDateTime(item.createdAtEpochMs), style = ArianaTypography.Caption.copy(color = ArianaColors.TextMuted))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileScreen(
    state: ArianaAppUiState,
    onOpenNotifications: () -> Unit,
    onOpenSettings: (String) -> Unit,
    onOpenAdminPanel: () -> Unit,
    onToggleOfflineSim: (Boolean) -> Unit,
    onLogout: () -> Unit
) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user ?: return
    var showLogoutConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("پروفایل و حساب کاربری", style = ArianaTypography.ScreenTitle)

        // User Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ArianaColors.Surface,
            border = BorderStroke(1.dp, ArianaColors.Border)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileAvatar(fullName = user.fullName, size = 58.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(user.fullName, style = ArianaTypography.SectionHeading)
                    Text(user.phone, style = ArianaTypography.Secondary)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(8.dp), color = ArianaColors.PrimaryBlueSoft) {
                            Text(
                                text = "واحد پولی: ${user.currency.persianName}",
                                style = ArianaTypography.Caption.copy(color = ArianaColors.PrimaryDarkBlue),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Surface(shape = RoundedCornerShape(8.dp), color = ArianaColors.SurfaceMuted) {
                            Text(
                                text = "شناسه: ${user.id.take(10)}",
                                style = ArianaTypography.Caption,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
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
                            Text("ورود به پنل مدیریت NetPlus", style = ArianaTypography.CardTitle.copy(color = Color.White))
                            Text("مدیریت سفارش‌ها، شارژ حساب کاربران، محصولات و گزارش‌ها", style = ArianaTypography.Caption.copy(color = Color.White.copy(alpha = 0.85f)))
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = Color.White)
                }
            }
        }

        // Menu Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ArianaColors.Surface,
            border = BorderStroke(1.dp, ArianaColors.Border)
        ) {
            Column {
                ProfileMenuRow("معلومات حساب", Icons.Outlined.PersonOutline) { onOpenSettings("account") }
                HorizontalDivider(color = ArianaColors.Divider)
                ProfileMenuRow("تنظیمات امنیتی و رمز عبور", Icons.Outlined.Security) { onOpenSettings("security") }
                HorizontalDivider(color = ArianaColors.Divider)
                ProfileMenuRow("زبان اپلیکیشن (${state.localPrefs.selectedLanguage})", Icons.Outlined.Language) { onOpenSettings("language") }
                HorizontalDivider(color = ArianaColors.Divider)
                ProfileMenuRow("اعلان‌ها", Icons.Outlined.Notifications, onClick = onOpenNotifications)
                HorizontalDivider(color = ArianaColors.Divider)
                ProfileMenuRow("پشتیبانی و تماس با ما", Icons.Outlined.HeadsetMic) { onOpenSettings("support") }
                HorizontalDivider(color = ArianaColors.Divider)
                ProfileMenuRow("درباره NetPlus و قوانین", Icons.Outlined.Info) { onOpenSettings("about") }
            }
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
private fun ProfileMenuRow(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = title, tint = ArianaColors.PrimaryBlue, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(title, style = ArianaTypography.BodyMedium)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = ArianaColors.TextMuted)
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
    var fullName by remember(user.fullName) { mutableStateOf(user.fullName) }
    var phone by remember(user.phone) { mutableStateOf(user.phone) }
    var currentPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ArianaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        AppHeader(title = "تنظیمات و پشتیبانی", showBack = true, onBack = onBack)

        Column(
            modifier = Modifier.padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!state.actionMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(14.dp), color = ArianaColors.SuccessSoft) {
                    Text(state.actionMessage, style = ArianaTypography.BodyMedium.copy(color = ArianaColors.Success), modifier = Modifier.padding(12.dp))
                }
            }
            if (!state.actionError.isNullOrBlank()) {
                ErrorState(state.actionError)
            }

            // Support Contact Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("پشتیبانی و تماس با ما", style = ArianaTypography.SectionHeading)
                    SupportLine("شماره تماس", state.settings.supportPhone)
                    SupportLine("تلگرام پشتیبانی", state.settings.supportTelegram)
                    SupportLine("ایمیل رسمی", state.settings.supportEmail)
                }
            }

            // Profile Edit Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("مدیریت پروفایل", style = ArianaTypography.SectionHeading)
                    AppTextField(value = fullName, onValueChange = { fullName = it }, label = "نام کامل")
                    val hosted = state.backendMode == com.example.data.repository.BackendMode.LiveSupabase
                    AppTextField(value = phone, onValueChange = { phone = it },
                        label = if (hosted) "شماره تماس اختیاری (+۹۳)" else "شماره موبایل")
                    if (hosted) Text("این شماره فقط برای تماس دربارهٔ سفارش است؛ شمارهٔ ورود حساب را تغییر نمی‌دهد.",
                        style = ArianaTypography.Caption.copy(color = ArianaColors.TextSecondary))
                    PrimaryButton(
                        text = "ذخیره مشخصات",
                        enabled = state.isOnline,
                        isLoading = state.actionInProgress,
                        onClick = { onUpdateProfile(fullName, phone) }
                    )
                }
            }

            // Security & Password Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("تغییر رمز عبور", style = ArianaTypography.SectionHeading)
                    AppTextField(value = currentPass, onValueChange = { currentPass = it }, label = "رمز عبور فعلی", isPassword = true)
                    AppTextField(value = newPass, onValueChange = { newPass = it }, label = "رمز عبور جدید", isPassword = true)
                    SecondaryButton(
                        text = "به‌روزرسانی رمز عبور",
                        enabled = state.isOnline,
                        onClick = { onChangePassword(currentPass, newPass) }
                    )
                }
            }

            // Language & Notifications Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("تنظیمات زبان و اعلان‌ها", style = ArianaTypography.SectionHeading)
                    val langs = listOf("dari" to "دری (اصلی)", "ps" to "پشتو (آماده‌سازی)", "en" to "English")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        langs.forEach { (code, label) ->
                            val selected = state.localPrefs.selectedLanguage == code
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectLanguage(code) },
                                label = { Text(label, style = ArianaTypography.Caption) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("دریافت اعلان‌های سفارش", style = ArianaTypography.BodyMedium)
                        Switch(
                            checked = state.localPrefs.notificationsEnabled,
                            onCheckedChange = onToggleNotifications
                        )
                    }
                }
            }

            // Terms, Privacy & Version
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ArianaColors.Surface,
                border = BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("قوانین و حریم خصوصی", style = ArianaTypography.SectionHeading)
                    Text("شرایط استفاده:", style = ArianaTypography.CardTitle)
                    Text(state.settings.termsText, style = ArianaTypography.Secondary)
                    Text("حریم خصوصی:", style = ArianaTypography.CardTitle)
                    Text(state.settings.privacyText, style = ArianaTypography.Secondary)
                    HorizontalDivider(color = ArianaColors.Divider)
                    Text("نسخه اپلیکیشن: ${state.settings.appVersion} • Novatech Technology Solutions", style = ArianaTypography.Caption)
                }
            }
        }
    }
}

@Composable
private fun SupportLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = ArianaTypography.Secondary)
        Text(value, style = ArianaTypography.BodyMedium.copy(color = ArianaColors.PrimaryBlue, fontWeight = FontWeight.SemiBold))
    }
}
