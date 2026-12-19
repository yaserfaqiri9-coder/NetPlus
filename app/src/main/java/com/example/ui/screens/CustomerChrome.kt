package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.example.R
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.navigation.*
import com.example.ui.theme.JahanFontFamily
import coil.compose.AsyncImage


internal val CustomerTextColor = com.example.ui.theme.ArianaColors.TextPrimary
internal val LinkBlue = com.example.ui.theme.ArianaColors.PrimaryBlue
internal val PriceGreen = com.example.ui.theme.ArianaColors.Success
internal val LineColor = com.example.ui.theme.ArianaColors.Border
internal val SoftField = com.example.ui.theme.ArianaColors.SurfaceSubtle
internal val Sky = Brush.verticalGradient(listOf(Color(0xff166fb7), Color(0xff0b5f9f)))
// Narrow inset highlight shared by the blue controls in the approved design.
internal fun Modifier.skySurface() = clip(com.example.ui.theme.JahanStyle.ControlShape).background(Sky).drawBehind {
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.Transparent),
        endY = 3.dp.toPx()))
    val edge = 2.dp.toPx()
    drawRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = .12f), Color.Transparent), endX = edge))
    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .12f)), startX = size.width - edge))
}

internal val LocalCustomerBack = staticCompositionLocalOf<(() -> Unit)?> { null }

internal fun moneyCode(value: Long, currency: Currency, plus: Boolean = false) =
    formatCurrencyAmount(value, currency, plus).substringBeforeLast(" ") + " " + currency.code

internal fun customerDate(time: Long) = formatPersianDateTime(time).substringBefore("،")
    .map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

internal fun customerStyle(size: Int = 14, bold: Boolean = false, color: Color = CustomerTextColor) =
    TextStyle(fontFamily = JahanFontFamily, fontSize = size.sp, color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, lineHeight = (size * 1.55f).toInt().sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

@Composable internal fun CustomerLabel(value: String, modifier: Modifier = Modifier, size: Int = 14,
    bold: Boolean = false, color: Color = CustomerTextColor, align: TextAlign = TextAlign.Start, max: Int = Int.MAX_VALUE) {
    Text(value, modifier, style = customerStyle(size, bold, color).copy(
        textDirection = if (value.startsWith("+") && value.drop(1).all { it.isDigit() }) TextDirection.Ltr else TextDirection.Rtl),
        textAlign = if (align == TextAlign.End) TextAlign.Left else align,
        maxLines = max, overflow = TextOverflow.Ellipsis)
}

@Composable internal fun Page(title: String?, back: (() -> Unit)? = LocalCustomerBack.current,
    content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().imePadding()) {
        val margin = maxWidth * .038f
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = margin)
            .padding(top = 10.dp, bottom = 48.dp)) {
            if (title != null) PageTitle(title, back)
            content()
        }
    }
}

@Composable internal fun BlueSquare(asset: Int, label: String, click: () -> Unit) {
    Box(Modifier.then(if (label == "بازگشت") Modifier.testTag("back_button") else Modifier).size(48.dp)
        .clickable(role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp).skySurface(), contentAlignment = Alignment.Center) {
            Image(painterResource(asset), label, Modifier.size(20.dp), colorFilter = ColorFilter.tint(Color.White))
        }
    }
}

@Composable internal fun PageTitle(title: String, back: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(bottom = 9.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) BlueSquare(R.drawable.jn_line_back, "بازگشت", back) else Spacer(Modifier.size(48.dp))
        CustomerLabel(title, Modifier.weight(1f).padding(horizontal = 9.dp), 16, true, align = TextAlign.Center)
        BlueSquare(R.drawable.jn_line_grid, "منو", LocalReferenceMenu.current)
    }
}

@Composable internal fun Paper(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.fillMaxWidth().shadow(6.dp, shape, ambientColor = Color(0xff263546),
        spotColor = Color(0xff607284)).background(Color.White, shape).padding(11.dp), content = content)
}

@Composable internal fun InfoLine(label: String, value: String, strong: Boolean = false,
    tint: Color = CustomerTextColor, strongLabel: Boolean = false, inline: Boolean = false) {
    if (inline) {
        CustomerLabel(label + "\u200a" + value, Modifier.fillMaxWidth().padding(vertical = 6.dp), color = tint)
        return
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        CustomerLabel(label, Modifier.weight(1f).padding(end = 9.dp), bold = strongLabel)
        CustomerLabel(value, Modifier.fillMaxWidth(.56f), bold = strong, color = tint, align = TextAlign.End)
    }
}

@Composable internal fun BlueAction(text: String, enabled: Boolean = true, tag: String = "",
    onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 48.dp)
        .then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag))
        .alpha(if (enabled) 1f else .55f).skySurface()
        .clickable(enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        CustomerLabel(text, size = 15, bold = true, color = Color.White, align = TextAlign.Center)
    }
}

@Composable internal fun Entry(value: String, change: (String) -> Unit, hint: String,
    type: KeyboardType = KeyboardType.Text, tag: String = "", enabled: Boolean = true, unit: String? = null) {
    val numeric = type in listOf(KeyboardType.Phone, KeyboardType.Number, KeyboardType.Decimal)
    BasicTextField(value, change, Modifier.padding(top = 5.dp, bottom = 8.dp).fillMaxWidth().heightIn(min = 48.dp)
        .then(if (tag.isEmpty()) Modifier else Modifier.testTag(tag)).semantics { contentDescription = hint }
        .background(SoftField, RoundedCornerShape(9.dp)).border(1.dp, LineColor, RoundedCornerShape(9.dp))
        .padding(12.dp), singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = type),
        textStyle = customerStyle().copy(textAlign = TextAlign.Right,
            textDirection = if (numeric) TextDirection.Ltr else TextDirection.Rtl),
        decorationBox = { inner ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) CustomerLabel(hint, color = Color(0xff718499))
                    inner()
                }
                if (unit != null) CustomerLabel(unit, Modifier.padding(start = 6.dp), color = Color(0xff687786))
            }
        })
}

@Composable internal fun CustomerAvatar(user: UserProfile) {
    val fallback = painterResource(R.drawable.jahan_orbit)
    val size = Modifier.size(43.dp).clip(CircleShape)
    if (user.avatarUrl.isNullOrBlank()) Image(fallback, "جهان نت", size)
    else AsyncImage(user.avatarUrl, null, size, error = fallback, placeholder = fallback, contentScale = ContentScale.Crop)
}

@Composable internal fun CustomerRail(active: Int, select: (Int) -> Unit) {
    val names = listOf("خانه","تراکنش‌ها","منو","سفارش‌ها","شبکه")
    val images = listOf(R.drawable.jn_line_home, R.drawable.jn_line_trans, null,
        R.drawable.jn_line_docs, R.drawable.jn_line_team)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 4.dp),
        contentAlignment = Alignment.TopCenter) {
        Row(Modifier.fillMaxWidth(.95f).heightIn(min = 66.dp)
            .drawBehind {
                val r = size.height / 2
                val edge = 8.dp.toPx()
                drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(-edge,6.dp.toPx()-edge),
                    androidx.compose.ui.geometry.Size(size.width+2*edge, size.height+2*edge),
                    androidx.compose.ui.geometry.CornerRadius(r+edge))
            }.background(Color(0xffd8ecff), CircleShape)
            .padding(horizontal = 7.dp, vertical = 7.dp)) {
            names.forEachIndexed { index, name ->
                val asset = images[index]
                val chosen = active == index
                val tint = if (chosen) Color(0xff0063ae) else Color(0xff445d74)
                if (asset == null) Spacer(Modifier.weight(1f))
                else Column(Modifier.weight(1f).offset(x = when(index) { 0 -> .5.dp; 4 -> (-.5).dp; else -> 0.dp }).heightIn(min = 52.dp).semantics { selected = chosen }
                    .testTag("customer_tab_$index").clickable(role = Role.Tab) { select(index) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.size(24.dp,3.dp).background(if (chosen) Color(0xff0766af) else Color.Transparent))
                    Spacer(Modifier.height(7.dp))
                    Image(painterResource(asset), null, Modifier.size(23.dp,21.dp).alpha(if (chosen) 1f else .72f),
                        colorFilter = if (chosen) ColorFilter.tint(tint) else null)
                    CustomerLabel(name, Modifier.padding(top = 1.dp), 11, chosen, tint, TextAlign.Center)
                }
            }
        }
        Box(Modifier.offset(y = (-17).dp).size(58.dp).shadow(8.dp, CircleShape, ambientColor = Color(0xff165381), spotColor = Color(0xff165381))
            .background(Color(0xff0564ae)).testTag("customer_tab_2")
            .clickable(role = Role.Button, onClickLabel = "منو") { select(2) }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(20.dp).semantics { contentDescription = "منو" }) {
                drawLine(Color.White, center.copy(x = 0f), center.copy(x = size.width), 3.dp.toPx())
                drawLine(Color.White, center.copy(y = 0f), center.copy(y = size.height), 3.dp.toPx())
            }
        }
    }
}

@Composable internal fun CustomerActions(back: () -> Unit, navigate: (Any) -> Unit) {
    val routes = listOf(RouteAddBalance, RouteWallet, RouteHawala, RouteFinance, RouteTransactions, RouteOrders)
    val assets = listOf(R.drawable.jn_receipt, R.drawable.jn_wallet, R.drawable.jn_transfer,
        R.drawable.jn_report, R.drawable.jn_transactions, R.drawable.jn_orders)
    Page("انواع تراکنش‌ها", back) {
        CustomerGroup {
            listOf("ثبت رسید پرداخت","کیف پول من","درخواست حواله","گزارش مالی","تراکنش‌های بیلانس","سفارش‌ها")
                .forEachIndexed { i, label ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 62.dp), color = LineColor)
                    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp)
                        .clickable(role = Role.Button) { navigate(routes[i]) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(assets[i]), null, Modifier.size(40.dp)
                            .background(SoftField, RoundedCornerShape(10.dp)).padding(3.dp))
                        CustomerLabel(label, Modifier.weight(1f).padding(horizontal = 10.dp), 15)
                        CustomerLabel("‹", size = 20, color = LinkBlue)
                    }
                }
        }
    }
}

@Composable internal fun CustomerSheet(back: () -> Unit, navigate: (Any) -> Unit, logout: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val rows = listOf(
        listOf("تماس با ما" to RouteSettingsSupport("support")),
        listOf("حساب کاربری" to RouteProfile,"تنظیمات" to RouteSettingsSupport("language"),"راهنما" to RouteSettingsSupport("about")),
        listOf("تغییر رمز ورود" to RouteSettingsSupport("security"),"اطلاعات کاربر" to RouteIdentity),
        listOf("گزارش مالی" to RouteFinance,"اعلان‌ها" to RouteNotifications),
        listOf("حواله" to RouteHawala,"همهٔ بسته‌ها" to RouteSearch),
        listOf("خروج از حساب" to null))
    val icons = listOf(
        listOf(Icons.Outlined.SupportAgent),
        listOf(Icons.Outlined.Person, Icons.Outlined.Settings, Icons.Outlined.HelpOutline),
        listOf(Icons.Outlined.Lock, Icons.Outlined.Badge),
        listOf(Icons.Outlined.Receipt, Icons.Outlined.Notifications),
        listOf(Icons.Outlined.Send, Icons.Outlined.Search),
        listOf(Icons.Outlined.Logout))
    androidx.activity.compose.BackHandler(!confirm) { back() }
    Box(Modifier.fillMaxSize().background(Color(0x7514181e)).clickable(
        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        indication = null, onClick = back).safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CustomerLabel("دسترسی سریع", Modifier.weight(1f), 16, true)
                IconButton(onClick = back) { Icon(Icons.Outlined.Close, "بستن", tint = CustomerTextColor) }
            }
            rows.forEachIndexed { i, row ->
                Row(Modifier.fillMaxWidth().padding(top = 7.dp, start = 3.dp, end = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { j, (text, route) ->
                        Column(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp))
                            .background(SoftField).border(1.dp, LineColor, RoundedCornerShape(10.dp)).clickable(role = Role.Button) {
                                if (route == null) confirm = true else { back(); navigate(route) }
                            }.padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(icons[i][j], null, Modifier.size(20.dp),
                                tint = if (route == null) Color(0xffa32727) else LinkBlue)
                            CustomerLabel(text, align = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
    if (confirm) ConfirmationDialog("خروج از حساب", "از حساب خود خارج می‌شوید؟", "خروج",
        isDestructive = true, onConfirm = { confirm = false; back(); logout() }, onDismiss = { confirm = false })
}
