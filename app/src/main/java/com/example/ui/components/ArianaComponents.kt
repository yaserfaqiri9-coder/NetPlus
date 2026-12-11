package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.Currency
import com.example.domain.model.formatCurrencyAmount
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography
import com.example.ui.theme.JahanFontFamily

@Composable
fun ArianaLogoMark(modifier: Modifier = Modifier, size: Dp = 34.dp) {
    Image(painterResource(com.example.R.drawable.jahan_orbit), "جهان نت", modifier.size(size), contentScale = ContentScale.Fit)
}

@Composable
fun ProfileAvatar(fullName: String, modifier: Modifier = Modifier, size: Dp = 39.dp, onClick: (() -> Unit)? = null) {
    Box(modifier.size(size).clip(CircleShape).background(ArianaColors.PrimaryBlueSoft)
        .then(if(onClick!=null) Modifier.clickable(onClick=onClick) else Modifier),
        contentAlignment=Alignment.Center) {
        Text(fullName.trim().take(1).ifBlank { "•" },style=ArianaTypography.SectionHeading,color=ArianaColors.PrimaryBlue)
    }
}

@Composable
fun NotificationButton(
    unreadCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .shadow(4.dp, RoundedCornerShape(14.dp), ambientColor = ArianaColors.ShadowColor.copy(alpha = 0.06f))
            .clip(RoundedCornerShape(14.dp))
            .background(ArianaColors.Surface)
            .border(1.dp, ArianaColors.Border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("notification_button"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Notifications,
            contentDescription = "اعلان‌ها",
            tint = ArianaColors.TextPrimary,
            modifier = Modifier.size(22.dp)
        )
        if (unreadCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 9.dp, end = 10.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(ArianaColors.Error)
                    .border(1.5.dp, ArianaColors.Surface, CircleShape)
            )
        }
    }
}

@Composable
fun AppHeader(title: String? = null, subtitle: String? = null, userName: String = "",
    unreadCount: Int = 0, showLogoBrand: Boolean = false, showBack: Boolean = false,
    onBack: (() -> Unit)? = null, onNotificationsClick: () -> Unit = {}, onProfileClick: () -> Unit = {},
    trailingContent: (@Composable () -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null, onReportClick: (() -> Unit)? = null) {
    if (!showLogoBrand) {
        JahanHeader(title ?: "جهان نت", subtitle, start = {
            if (showBack && onBack != null) ReferenceHeaderAction("back", "بازگشت", onBack, Modifier.testTag("back_button"))
            else ProfileAvatar(userName, size = 38.dp, onClick = onProfileClick)
        }, end = {
            if (trailingContent != null) trailingContent()
            else ReferenceHeaderAction("menu", "منو", onMenuClick ?: LocalReferenceMenu.current)
        })
        return
    }
    Row(Modifier.fillMaxWidth().height(60.dp).background(ArianaColors.SurfaceMuted).padding(horizontal = 17.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        if (showLogoBrand) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                ArianaLogoMark(modifier = Modifier.size(48.dp).clickable(onClick = onProfileClick), size = 48.dp)
                Column {
                    Text("جهان نت", fontFamily = com.example.ui.theme.JahanFontFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = ArianaColors.TextPrimary)
                    Text("خدمات دیجیتالی", style = ArianaTypography.Caption.copy(fontSize = 11.sp))
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ReferenceHeaderAction("menu", "منو", onMenuClick ?: LocalReferenceMenu.current)
                ReferenceHeaderAction("report", "گزارش مالی", onReportClick ?: onProfileClick)
                Box {
                    ReferenceHeaderAction("bell", "اعلان‌ها", onNotificationsClick, Modifier.testTag("notification_button"))
                    if (unreadCount > 0) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(5.dp).background(ArianaColors.Error, CircleShape))
                }
            }
            }

        }
    }
}

@Composable
internal fun JahanHeader(title:String, subtitle:String?=null, start:@Composable ()->Unit, end:@Composable ()->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).background(ArianaColors.SurfaceMuted)
        .padding(horizontal=12.dp, vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.widthIn(min=44.dp), contentAlignment=Alignment.Center){ start() }
        Column(Modifier.weight(1f).padding(horizontal=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Text(title,style=ArianaTypography.ScreenTitle,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(!subtitle.isNullOrBlank())Text(subtitle,style=ArianaTypography.Caption,maxLines=1)
        }
        Box(Modifier.widthIn(min=44.dp), contentAlignment=Alignment.Center){ end() }
    }
}

@Composable
private fun ReferenceHeaderAction(icon: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(Color.White)
        .border(1.dp, Color(0xFFE5EBF2), RoundedCornerShape(13.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        ReferenceIcon(icon, label)
    }
}

enum class BottomNavTab(val routeKey: String, val label: String) {
    HOME("home", "خانه"),
    SERVICES("services", "خدمات"),
    WALLET("wallet", "کیف پول"),
    ORDERS("orders", "سفارش‌ها"),
    PROFILE("profile", "پروفایل"),
    TRANSACTIONS("transactions", "تراکنش‌ها"),
    NETWORK("network", "شبکه")
}

@Composable
fun BottomNavigation(selectedTab: BottomNavTab, onSelectTab: (BottomNavTab) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 11.dp, end = 11.dp, bottom = 8.dp, top = 5.dp)) {
        Row(Modifier.fillMaxWidth().height(65.dp).clip(RoundedCornerShape(24.dp)).background(Color.White)
            .border(1.dp, Color(0xFFE3EAF3), RoundedCornerShape(24.dp)).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            listOf(BottomNavTab.HOME, BottomNavTab.TRANSACTIONS, BottomNavTab.WALLET, BottomNavTab.ORDERS, BottomNavTab.NETWORK).forEach { tab ->
                val selected = selectedTab == tab
                if (tab == BottomNavTab.WALLET) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(Modifier.offset(y = (-12).dp).size(54.dp).clip(CircleShape).background(ArianaColors.PrimaryBlue)
                            .border(3.dp, ArianaColors.Background, CircleShape).clickable { onSelectTab(tab) }.testTag("bottom_nav_${tab.routeKey}"), contentAlignment = Alignment.Center) {
                            Text("+", color = Color.White, fontSize = 31.sp, fontFamily = JahanFontFamily)
                        }
                    }
                } else Column(Modifier.weight(1f).clickable { onSelectTab(tab) }.testTag("bottom_nav_${tab.routeKey}").padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val tint = if (selected) ArianaColors.PrimaryBlue else Color(0xFF6B798E)
                    ReferenceIcon(when(tab) { BottomNavTab.HOME -> "home"; BottomNavTab.TRANSACTIONS -> "trans"; BottomNavTab.ORDERS -> "docs"; else -> "team" }, tab.label, Modifier.size(22.dp), tint)
                    Spacer(Modifier.height(3.dp))
                    Text(tab.label, style = ArianaTypography.Caption.copy(fontSize = 10.5.sp, fontWeight = if(selected) FontWeight.Medium else FontWeight.Normal, color = tint))
                }
            }
        }
    }
}

/**
 * Blue gradient balance card matching Reference Image 1:
 * Right (RTL start): White circular `+` button + Balance label/amount
 * Left (RTL end): Translucent rounded square wallet icon
 */
@Composable
fun BalanceCard(balanceMinor: Long, currency: Currency, onAddBalanceClick: () -> Unit, modifier: Modifier = Modifier, onCardClick: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 78.dp).clip(RoundedCornerShape(13.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF087CF1), Color(0xFF1260D9))))
        .clickable(onClick = onCardClick ?: onAddBalanceClick).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(com.example.R.drawable.ref_wallet), null,
            Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xEDFFFFFF))
                .clickable(onClick = onAddBalanceClick).testTag("balance_add_button"))
        Spacer(Modifier.width(10.dp))
        Text("موجودی", style = ArianaTypography.BodyMedium.copy(fontSize = 13.sp, color = Color.White))
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.Start) {
            val amount = formatCurrencyAmount(balanceMinor, currency).removeSuffix(" ${currency.symbolLabel}")
            Text(amount, style = ArianaTypography.BalanceAmount.copy(fontSize = 25.sp, fontFamily = com.example.ui.theme.JahanFontFamily, fontWeight = FontWeight.Normal), modifier = Modifier.testTag("balance_amount_text"))
            Text(currency.symbolLabel, style = ArianaTypography.Caption.copy(color = Color(0xFFE1EEFF), fontSize = 11.sp))
        }
    }
}

@Composable
fun QuickActionCard(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    Surface(
        modifier = modifier
            .height(84.dp)
            .shadow(4.dp, RoundedCornerShape(18.dp), ambientColor = ArianaColors.ShadowColor.copy(alpha = 0.05f))
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        shape = RoundedCornerShape(18.dp),
        color = ArianaColors.Surface,
        border = BorderStroke(1.dp, ArianaColors.Border.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = ArianaColors.PrimaryBlue,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                style = ArianaTypography.Caption.copy(
                    color = ArianaColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun OfflineIndicator(
    lastSyncEpochMs: Long,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArianaSpacing.ScreenHorizontal, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = ArianaColors.PendingSoft,
        border = BorderStroke(1.dp, ArianaColors.Pending.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.WifiOff,
                contentDescription = "آفلاین",
                tint = ArianaColors.Pending,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "اتصال اینترنت برقرار نیست",
                    style = ArianaTypography.BodyMedium.copy(
                        color = ArianaColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = "حالت مشاهده فقط خواندنی | آخرین همگام‌سازی: ${formatShortTime(lastSyncEpochMs)}",
                    style = ArianaTypography.Caption.copy(color = ArianaColors.TextSecondary)
                )
            }
        }
    }
}

@Composable
fun GameThumbnail(
    imageKey: String,
    title: String,
    modifier: Modifier = Modifier
) {
    val resId = drawableForImageKey(imageKey)
    val remoteArtwork = com.example.data.remote.catalogArtworkUrl(imageKey)
    if (remoteArtwork != null) {
        coil.compose.AsyncImage(model = remoteArtwork, contentDescription = title,
            contentScale = ContentScale.Crop, modifier = modifier.background(ArianaColors.PrimaryBlue))
    } else if (resId != null) {
        Image(
            painter = painterResource(id = resId),
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        val bgGradient = when (imageKey.lowercase()) {
            "internet" -> listOf(Color(0xFF0075DF), Color(0xFF004C99))
            "recharge" -> listOf(Color(0xFF0D9488), Color(0xFF0F766E))
            else -> listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))
        }
        val icon = when (imageKey.lowercase()) {
            "internet" -> Icons.Outlined.Wifi
            "recharge" -> Icons.Outlined.PhoneAndroid
            else -> Icons.Outlined.SportsEsports
        }
        Box(
            modifier = modifier.background(Brush.linearGradient(bgGradient)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
fun UcCoinBadge(
    serviceCode: String = "UC",
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val goldDark = Color(0xFFD97706)
        val goldMid = Color(0xFFF59E0B)
        val goldLight = Color(0xFFFDE68A)

        // Bottom stack layer
        drawRoundRect(
            color = goldDark,
            topLeft = Offset(w * 0.14f, h * 0.56f),
            size = Size(w * 0.72f, h * 0.24f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
        // Middle stack layer
        drawRoundRect(
            color = goldMid,
            topLeft = Offset(w * 0.12f, h * 0.36f),
            size = Size(w * 0.76f, h * 0.26f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
        // Top coin face
        drawRoundRect(
            brush = Brush.linearGradient(listOf(goldLight, goldMid)),
            topLeft = Offset(w * 0.10f, h * 0.16f),
            size = Size(w * 0.80f, h * 0.28f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.55f),
            topLeft = Offset(w * 0.18f, h * 0.22f),
            size = Size(w * 0.64f, h * 0.16f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = Stroke(width = 1.5f, cap = StrokeCap.Round)
        )
    }
}
