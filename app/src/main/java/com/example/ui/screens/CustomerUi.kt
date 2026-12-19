package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.formatPersianDateTime
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography

internal val CustomerBlue = PanelBlue
internal val CustomerInk = PanelInk

@Composable
internal fun CustomerHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    action: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().background(ArianaColors.Surface)
        .padding(horizontal = 15.dp, vertical = 6.dp).heightIn(min = 46.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.widthIn(min = 36.dp), contentAlignment = Alignment.Center) {
            if (onBack != null) BlueSquare(com.example.R.drawable.jn_line_back, "بازگشت", onBack)
        }
        CustomerLabel(title, Modifier.weight(1f).padding(horizontal = 9.dp), size = 16,
            bold = true, align = TextAlign.Center)
        Row(Modifier.widthIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically, content = action)
    }
}

@Composable
internal fun CustomerGroup(content: @Composable ColumnScope.() -> Unit) = AdminPanelGroup(content)

@Composable
internal fun CustomerRowLink(title: String, icon: ImageVector, subtitle: String = "", onClick: () -> Unit) =
    AdminNavigationRow(title, icon, subtitle, onClick = onClick)

@Composable
internal fun CustomerEmpty(title: String, message: String, icon: ImageVector) {
    CustomerGroup {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.background(ArianaColors.PrimaryBlueSoft, CircleShape).padding(13.dp), tint = CustomerBlue)
            Text(title, style = ArianaTypography.CardTitle, color = CustomerInk, textAlign = TextAlign.Center)
            if (message.isNotBlank()) Text(message, style = ArianaTypography.Secondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun CustomerOffline(lastSync: Long?) {
    Row(Modifier.fillMaxWidth().background(Color(0xFFFFF4DE), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.WifiOff,null,tint = Color(0xFF895400))
        Column(Modifier.weight(1f)) {
            Text("اینترنت قطع است", style = ArianaTypography.BodyMedium, color = CustomerInk)
            Text(if (lastSync != null && lastSync > 0) "آخرین به‌روزرسانی  ·  " + formatPersianDateTime(lastSync)
                else "اطلاعات نمایش‌داده‌شده ممکن است قدیمی باشد.", style = ArianaTypography.Caption)
        }
    }
}

@Composable
internal fun CustomerTabs(selected: Int, onSelect: (Int) -> Unit) = CustomerRail(selected, onSelect)
