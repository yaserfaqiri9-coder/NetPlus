package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import com.example.data.remote.JahanApiException
import com.example.domain.model.Currency
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.model.Wallet
import com.example.ui.components.ReferenceDialog
import com.example.ui.components.LocalBusinessPages
import com.example.ui.theme.ArianaColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.util.UUID

internal fun currencyChangeBlock(user: UserProfile, wallet: Wallet): String? = when {
    user.role != UserRole.CUSTOMER || wallet.userId != user.id || wallet.currency != user.currency ->
        "اطلاعات حساب را دوباره دریافت کنید."
    wallet.balanceMinor != 0L -> "تغییر ارز فقط با موجودی صفر امکان دارد."
    else -> null
}

private fun currencyChangeError(error: Exception): String = when (error.message) {
    "NONZERO_WALLET" -> "موجودی حساب تغییر کرده است. فقط حساب با موجودی صفر قابل تغییر است."
    "OPEN_FINANCIAL_REQUEST" -> "ابتدا سفارش یا درخواست شارژ باز این مشتری را بررسی کنید."
    "WALLET_CURRENCY_CHANGED", "REQUEST_CONFLICT" -> "اطلاعات حساب تغییر کرده است. صفحهٔ مشتری را دوباره باز کنید."
    else -> when ((error as? JahanApiException)?.statusCode) {
        401, 403 -> "برای این کار ورود دوبارهٔ مدیر لازم است."
        400, 404 -> "این تغییر در سرور فعلی در دسترس نیست."
        else -> "نتیجه دریافت نشد. برای بررسی، همین درخواست را دوباره بفرستید."
    }
}

@Composable
internal fun AdminCurrencyChange(user: UserProfile, wallet: Wallet, onChanged: () -> Unit) {
    val blocked = currencyChangeBlock(user, wallet)
    val scope = rememberCoroutineScope()
    val pages = LocalBusinessPages.current
    var open by rememberSaveable(user.id, wallet.currency) { mutableStateOf(false) }
    var target by rememberSaveable(user.id, wallet.currency) { mutableStateOf("") }
    var request by rememberSaveable(user.id, wallet.currency, target) { mutableStateOf("") }
    var reviewing by rememberSaveable(user.id, wallet.currency) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember(user.id, wallet.currency, target) { mutableStateOf<String?>(null) }
    var submitted by rememberSaveable(user.id, wallet.currency) { mutableStateOf(false) }
    val selected = Currency.entries.firstOrNull { it.code == target && it != wallet.currency }
    fun dismiss() { if (!busy) { open = false; reviewing = false; error = null } }
    Column(Modifier.fillMaxWidth()) {
        TextButton(
            enabled = blocked == null && !busy,
            onClick = { if (submitted) onChanged() else open = true },
            modifier = Modifier.testTag("admin_change_currency")
        ) {
            Text(if (submitted) "تغییر ثبت شد · تازه‌سازی حساب" else "تغییر ارز حساب")
        }
        if (blocked != null) Text(blocked, style = MaterialTheme.typography.bodySmall)
    }
    if (!open || blocked != null) return
    ReferenceDialog(if (reviewing) "تأیید تغییر ارز" else "تغییر ارز حساب", ::dismiss, actions = {
        TextButton(enabled = !busy, onClick = { if (reviewing) reviewing = false else dismiss() }) {
            Text(if (reviewing) "بازگشت" else "انصراف")
        }
        Button(enabled = !busy && selected != null, onClick = {
            if (!reviewing) reviewing = true
            else if (selected != null && !busy) {
                if (request.isBlank()) request = UUID.randomUUID().toString()
                val key = request
                busy = true
                error = null
                scope.launch {
                    try {
                        val result = JahanApi.rpc("admin_change_customer_currency", buildJsonObject {
                            put("p_customer", user.id)
                            put("p_expected_currency", wallet.currency.code)
                            put("p_currency", selected.code)
                            put("p_request_id", key)
                        })
                        val reply = Json.parseToJsonElement(result.data).jsonObject
                        check(reply["request_id"]?.jsonPrimitive?.content == key &&
                            reply["currency"]?.jsonPrimitive?.content == selected.code)
                        submitted = true
                        open = false
                        if (pages != null) pages.invalidate()
                        onChanged()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = currencyChangeError(e)
                    } finally { busy = false }
                }
            }
        }, modifier = Modifier.testTag("admin_currency_continue")) {
            Text(if (busy) "در حال ثبت…" else if (reviewing) "تأیید تغییر" else "ادامه")
        }
    }) {
        Text(user.fullName, style = MaterialTheme.typography.titleMedium)
        Text("ارز فعلی  ·  " + wallet.currency.persianName)
        if (reviewing) {
            Text("ارز جدید  ·  " + selected?.persianName.orEmpty(), color = ArianaColors.PrimaryBlue)
            Text("ارز سفارش‌ها و تراکنش‌های قبلی تغییر نمی‌کند.")
        } else {
            Currency.entries.filter { it != wallet.currency }.forEach { unit ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .selectable(selected == unit, role = Role.RadioButton, onClick = { target = unit.code })
                    .testTag("currency_"+unit.code), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == unit, onClick = null)
                    Spacer(Modifier.width(10.dp))
                    Text(unit.persianName + "  ·  " + unit.code)
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
