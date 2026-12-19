package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.AdminReportingRemote
import com.example.data.remote.JahanApi
import com.example.domain.model.Currency
import com.example.domain.model.formatCurrencyAmount
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.boolean
import com.example.ui.components.*
import com.example.ui.theme.*
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import kotlin.time.Instant

internal val PanelInk = ArianaColors.TextPrimary
internal val PanelBlue = ArianaColors.PrimaryBlue

@Composable
internal fun AdminPanelHeader(title: String, onBack: () -> Unit) = CustomerHeader(title, onBack)

@Composable
internal fun AdminPanelGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = JahanStyle.CardShape, color = ArianaColors.Surface,
        shadowElevation = JahanStyle.CardElevation, border = BorderStroke(1.dp, ArianaColors.Divider)) {
        Column(content = content)
    }
}

@Composable
internal fun AdminPanelRow(title: String, icon: ImageVector, subtitle: String = "", onClick: () -> Unit) {
    AdminNavigationRow(title, icon, subtitle, onClick = onClick)
}

@Composable
internal fun AdminNavigationRow(
    title: String, icon: ImageVector, subtitle: String = "", count: String? = null,
    tint: Color = PanelBlue, onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp)
        .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(38.dp).background(tint.copy(alpha = .09f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = tint)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = ArianaTypography.BodyMedium, color = PanelInk)
            if (subtitle.isNotEmpty()) Text(subtitle, style = ArianaTypography.Caption)
        }
        if (count != null) Text(count, Modifier.background(ArianaColors.SurfaceMuted, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp), style = ArianaTypography.CardTitle, color = PanelInk)
        Icon(Icons.Outlined.ChevronLeft, null, Modifier.size(18.dp), tint = ArianaColors.TextMuted)
    }
}

@Composable
internal fun AdminPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        AdminPanelHeader(title, onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun AdminPanelMenu(entries: List<Triple<String, ImageVector, () -> Unit>>) {
    AdminPanelGroup {
        entries.forEachIndexed { index, (name, image, open) ->
            if (index != 0) HorizontalDivider(color = ArianaColors.Divider)
            AdminPanelRow(name, image, onClick = open)
        }
    }
}

@Composable
internal fun AdminFinanceHub(adminId: String?, onBack: () -> Unit, treasury: (Currency) -> Unit, deposits: () -> Unit, credit: () -> Unit,
                             hawala: () -> Unit, payments: () -> Unit, transactions: () -> Unit, reports: () -> Unit) {
    var currency by rememberSaveable { mutableStateOf(Currency.AFN) }
    var balance by remember(adminId, currency) { mutableStateOf<String?>(null) }
    LaunchedEffect(adminId, currency) {
        if (adminId == null) return@LaunchedEffect
        try {
            val args = treasuryReportArgs(currency, "مجموع", 0, TreasuryFilters())
            val report = parseTreasuryReport(JahanApi.rpc("jahan_treasury_report", args).data, currency)
            balance = if (report.getValue("opened").jsonPrimitive.boolean)
                formatCurrencyAmount(report.getValue("balance").jsonPrimitive.long, currency)
            else "افتتاحیه ثبت نشده است"
        } catch (e: CancellationException) { throw e } catch (_: Exception) { balance = "دریافت نشد" }
    }
    AdminPage("مالی", onBack) {
        AdminPanelGroup {
            Column(Modifier.fillMaxWidth().clickable { treasury(currency) }.padding(16.dp)) {
                Text("موجودی صندوق " + currency.symbolLabel, style = ArianaTypography.Secondary)
                Text(balance ?: if (adminId == null) "در دسترس نیست" else "در حال دریافت…",
                    style = ArianaTypography.ScreenTitle, color = PanelInk)
                Spacer(Modifier.height(8.dp))
                SegmentedControl(Currency.entries.map { it.symbolLabel }, currency.ordinal, { currency = Currency.entries[it] })
            }
        }
        Text("مدیریت پول", style = ArianaTypography.SectionHeading, color = PanelInk)
        AdminPanelMenu(listOf(
            Triple("صندوق اصلی", Icons.Outlined.AccountBalance) { treasury(currency) },
            Triple("درخواست‌های شارژ", Icons.Outlined.CreditCard, deposits),
            Triple("شارژ دستی", Icons.Outlined.AddCard, credit),
            Triple("حواله‌ها", Icons.Outlined.Send, hawala)))
        Text("حسابداری", style = ArianaTypography.SectionHeading, color = PanelInk)
        AdminPanelMenu(listOf(
            Triple("روش‌های پرداخت", Icons.Outlined.Payment, payments),
            Triple("تراکنش‌ها", Icons.Outlined.SwapHoriz, transactions),
            Triple("گزارش‌ها", Icons.Outlined.BarChart, reports)))
    }
}

@Composable
internal fun AdminMoreHub(onBack: () -> Unit, catalog: () -> Unit, settings: (String) -> Unit, logout: () -> Unit) {
    var exiting by remember { mutableStateOf(false) }
    AdminPage("بیشتر", onBack) {
        Text("فروشگاه", style = ArianaTypography.SectionHeading, color = PanelInk)
        AdminPanelMenu(listOf(
            Triple("مدیریت خدمات", Icons.Outlined.Inventory2, catalog),
            Triple("ارسال اعلان", Icons.Outlined.Campaign) { settings("announcements") }))
        Text("حساب و تنظیمات", style = ArianaTypography.SectionHeading, color = PanelInk)
        AdminPanelMenu(listOf(
            Triple("تنظیمات عمومی", Icons.Outlined.Tune) { settings("settings") },
            Triple("امنیت حساب", Icons.Outlined.Shield) { settings("security") }))
        SecondaryButton(text = "خروج از حساب", tint = ArianaColors.Error, onClick = { exiting = true })
    }
    if (exiting) ConfirmationDialog("خروج از حساب", "از حساب مدیریت خارج می‌شوید؟", "خروج",
        isDestructive = true, onConfirm = { exiting = false; logout() }, onDismiss = { exiting = false })
}

@Composable
internal fun AdminServicesHub(onBack: () -> Unit, open: (Int) -> Unit) {
    AdminPage("مدیریت خدمات", onBack) {
        AdminPanelMenu(listOf(
            Triple("بسته‌ها و قیمت‌ها", Icons.Outlined.Inventory2) { open(0) },
            Triple("بازی‌ها و خدمات", Icons.Outlined.SportsEsports) { open(1) },
            Triple("اپراتورها", Icons.Outlined.SignalCellularAlt) { open(2) },
            Triple("دسته‌بندی‌ها", Icons.Outlined.GridView) { open(3) },
            Triple("بنرها", Icons.Outlined.Image) { open(4) }))
    }
}

@Composable
internal fun AdminWorkQueue(adminId: String?, orders: () -> Unit, deposits: () -> Unit, registrations: () -> Unit) {
    val counts = rememberAdminDashboardCounts(adminId)
    var requests by remember(adminId) { mutableStateOf<String?>(null) }
    LaunchedEffect(adminId) {
        if (adminId == null) return@LaunchedEffect
        try {
            // API returns at most 100 pending records. Never present that limit as a total.
            val size = JSONArray(JahanApi.request(HttpMethod.Get, "/api/manager/registrations").data).length()
            requests = if (size >= 100) "100+" else size.toString()
        } catch (e: CancellationException) { throw e } catch (_: Exception) { requests = null }
    }
    AdminPanelGroup {
        AdminNavigationRow("سفارش‌های منتظر", Icons.Outlined.ShoppingBag,
            count = counts?.openOrders?.toString(), tint = Color(0xFFAE5D05), onClick = orders)
        HorizontalDivider(color = ArianaColors.Divider)
        AdminNavigationRow("درخواست‌های شارژ", Icons.Outlined.CreditCard,
            count = counts?.pendingDeposits?.toString(), tint = Color(0xFF008568), onClick = deposits)
        HorizontalDivider(color = ArianaColors.Divider)
        AdminNavigationRow("عضویت‌های جدید", Icons.Outlined.PersonAdd,
            count = requests, tint = Color(0xFF7544D9), onClick = registrations)
    }
}

@Composable
internal fun AdminLatestActivity(adminId: String?, open: () -> Unit) {
    if (adminId == null) return
    var entries by remember(adminId) { mutableStateOf<List<Pair<String,String>>?>(null) }
    var failed by remember(adminId) { mutableStateOf(false) }
    LaunchedEffect(adminId) {
        try {
            entries = AdminReportingRemote.audit(adminId, null).rows.take(3).map {
                adminFinanceAuditLabel(it.action) to formatPersianDateTime(Instant.parse(it.createdAt).toEpochMilliseconds())
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("آخرین فعالیت‌ها", Modifier.weight(1f), style = ArianaTypography.SectionHeading, color = PanelInk)
        TextButton(onClick = open) { Text("مشاهده همه", color = PanelBlue) }
    }
    AdminPanelGroup {
        if (entries.isNullOrEmpty()) {
            Text(when { failed -> "دریافت فعالیت‌ها ممکن نشد"; entries == null -> "در حال دریافت…"; else -> "فعالیتی ثبت نشده است" },
                Modifier.padding(16.dp), style = ArianaTypography.Secondary)
        }
        entries.orEmpty().forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(color = ArianaColors.Divider)
            AdminPanelRow(item.first, Icons.Outlined.History, item.second, open)
        }
    }
}

@Composable
internal fun AdminBottomNavigation(selected: Int, open: (Int) -> Unit) {
    val labels = listOf("خانه", "سفارش‌ها", "مالی", "مشتریان", "بیشتر")
    val icons = listOf(Icons.Outlined.Home, Icons.Outlined.ShoppingBag, Icons.Outlined.AccountBalanceWallet,
        Icons.Outlined.People, Icons.Outlined.GridView)
    Surface(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 4.dp),
        color = JahanStyle.RailTint, shape = CircleShape) {
        Row(Modifier.fillMaxWidth().selectableGroup().heightIn(min = ArianaSpacing.BottomNavHeight).padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                val active = selected == index
                val color = if (active) PanelBlue else ArianaColors.TextSecondary
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).selectable(selected = active, role = Role.Tab) { open(index) }
                    .padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(50.dp, 31.dp).background(if (active) Color.White else Color.Transparent,
                        CircleShape), contentAlignment = Alignment.Center) {
                        Icon(icons[index], null, Modifier.size(22.dp), tint = color)
                    }
                    Text(label, style = ArianaTypography.Caption, fontSize = 11.sp, color = color, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}
