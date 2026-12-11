package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.Currency
import com.example.domain.model.formatCurrencyAmount
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography

@Composable
fun ReferenceMenuScreen(onBack: () -> Unit, onSelect: (String) -> Unit, showAdmin: Boolean = false) {
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
        AppHeader(title = "منو", showBack = true, onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            ReferencePanel {
                val items = listOf("خانه" to "home", "گزارش مالی" to "finance", "تراکنش‌ها" to "transactions", "سفارش‌ها" to "orders",
                    "افزایش موجودی" to "deposit", "اعلان‌ها" to "notifications", "حساب کاربری" to "profile", "خدمات" to "services",
                    "همهٔ بسته‌ها" to "search", "پشتیبانی" to "support") + if(showAdmin) listOf("پنل مدیریت" to "admin") else emptyList()
                items.forEachIndexed { index, (label, key) ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(key) }.padding(horizontal = 10.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = ArianaTypography.BodyMedium, modifier = Modifier.weight(1f))
                        Text("‹", color = ArianaColors.PrimaryBlue)
                    }
                    if(index < items.lastIndex) HorizontalDivider(color = ArianaColors.Border)
                }
            }
        }
    }
}

@Composable
fun ReferenceFinanceScreen(state: ArianaAppUiState, onBack: () -> Unit, onTransactions: () -> Unit) {
    val user = (state.authState as? AuthUiState.Authenticated)?.user
    val currency = state.wallet?.currency ?: user?.currency ?: Currency.AFN
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
        AppHeader(title = "گزارش مالی", showBack = true, onBack = onBack)
        Box(Modifier.padding(16.dp)) { ReferencePanel {
            Text("موجودی کیف پول",style = ArianaTypography.BodyMedium)
            Text(state.wallet?.let { formatCurrencyAmount(it.balanceMinor,currency) } ?: "—",style = ArianaTypography.ScreenTitle.copy(fontSize = 28.sp),modifier = Modifier.padding(vertical = 14.dp))
            PrimaryButton("مشاهده تراکنش‌ها",onTransactions)
        } }
    }
}
