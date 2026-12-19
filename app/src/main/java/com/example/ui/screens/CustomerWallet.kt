package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.components.*
import com.example.ui.theme.*

@Composable
internal fun CustomerWallet(state: ArianaAppUiState, user: UserProfile, back: () -> Unit,
                            charge: () -> Unit, history: () -> Unit) {
    val params = mapOf("user_id" to user.id)
    val deposits = rememberBusinessWindow(state, Pair("wallet-deposits", user.id),
        state.userDeposits.filter { it.userId == user.id }) { source, cursor -> source.deposits(params, cursor) }
    val wallet = state.wallet?.takeIf { it.userId == user.id }
    Page("کیف پول من", back) {
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        CustomerBalance(wallet)
        BlueAction("افزایش موجودی", state.isOnline && !state.actionInProgress, "wallet_add_balance_button", charge)
        TextButton(onClick = history) { CustomerLabel("همه تراکنش‌ها", color = LinkBlue) }
        val recent = state.userLedger.filter { it.userId == user.id }.take(10)
        if (recent.isNotEmpty()) {
            var expanded by remember(user.id) { mutableStateOf(false) }
            CustomerRowLink("تراکنش‌های اخیر", Icons.Outlined.Receipt,
                if (expanded) "بستن فهرست" else "نمایش فهرست") { expanded = !expanded }
            if (expanded) CustomerGroup {
                recent.forEachIndexed { index, tx ->
                    if (index > 0) HorizontalDivider(color = ArianaColors.Divider)
                    key(tx.id) { TransactionRow(tx) }
                }
            }
        }
        if (deposits.loading || deposits.error != null || deposits.rows.isNotEmpty() || deposits.page > 0) {
            Text("درخواست‌های شارژ", style = ArianaTypography.SectionHeading)
            if (deposits.rows.isNotEmpty()) CustomerGroup {
                deposits.rows.forEachIndexed { index, request ->
                    if (index > 0) HorizontalDivider(color = ArianaColors.Divider)
                    key(request.id) { DepositSummary(request) }
                }
            }
            CustomerPageControls(deposits)
        }
    }
}

@Composable
internal fun CustomerPageControls(window: BusinessWindow<*>) {
    if (window.loading || window.error != null || window.page > 0 || window.next != null)
        BusinessPageControls(window)
}

@Composable
internal fun CustomerBalance(wallet: Wallet?) {
    Column(Modifier.fillMaxWidth().background(ArianaColors.PrimaryBlueSoft, RoundedCornerShape(16.dp))
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("موجودی کیف پول", color = ArianaColors.PrimaryDeepBlue, style = ArianaTypography.BodyMedium)
        Text(wallet?.let { formatCurrencyAmount(it.balanceMinor, it.currency) } ?: "موجودی دریافت نشد",
            color = CustomerInk, style = ArianaTypography.ScreenTitle.copy(
                fontSize = if (wallet == null) 17.sp else 25.sp, lineHeight = 36.sp))
        if (wallet != null && wallet.updatedAtEpochMs > 0) Text("آخرین دریافت " + formatPersianDateTime(wallet.updatedAtEpochMs),
            style = ArianaTypography.Caption)
    }
}

@Composable
private fun DepositSummary(request: DepositRequest) {
    var open by remember { mutableStateOf(false) }
    CustomerRowLink(formatCurrencyAmount(request.amountMinor,request.currency), Icons.Outlined.CreditCard,
        request.status.persianLabel + " · " + formatPersianDateTime(request.createdAtEpochMs)) { open = true }
    if (open) ReferenceDialog("جزئیات درخواست شارژ", { open = false }) {
        JahanReceipt(request.receipt())
        if (request.userName.isNotBlank()) MoneyField("نام مشتری", request.userName)
        MoneyField("مبلغ", formatCurrencyAmount(request.amountMinor,request.currency))
        MoneyField("وضعیت", request.status.persianLabel)
        MoneyField("شماره پیگیری", request.paymentReference)
        MoneyField("تاریخ درخواست", formatPersianDateTime(request.createdAtEpochMs))
        request.reviewedAtEpochMs?.let { MoneyField("تاریخ بررسی", formatPersianDateTime(it)) }
        if (request.notes.isNotBlank()) MoneyField("یادداشت", request.notes)
        request.adminNote?.takeIf { it.isNotBlank() }?.let { MoneyField("پاسخ مدیر", it) }
    }
}

@Composable
internal fun MoneyField(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = ArianaTypography.Caption)
        Text(value, style = ArianaTypography.BodyMedium, color = CustomerInk)
    }
}
