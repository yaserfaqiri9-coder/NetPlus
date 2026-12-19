package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.data.remote.AdminTotpRotation
import com.example.data.remote.PendingRotationFactor
import com.example.data.remote.RotationFactor
import com.example.data.remote.SupabaseAdminTotpGateway
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AdminTotpRotationPanel(userId: String) {
    val rotation = remember(userId) { AdminTotpRotation(SupabaseAdminTotpGateway(userId)) }
    var open by remember(userId) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("تعویض رمزساز مدیر")
    }
    if (open) AdminTotpRotationDialog(rotation) { open = false }
}

@Composable
internal fun AdminTotpRotationDialog(rotation: AdminTotpRotation, onClose: () -> Unit) {
    // Credentials live only in memory while the secure window is displayed.
    var factors by remember { mutableStateOf<List<RotationFactor>?>(null) }
    var selected by remember { mutableStateOf<RotationFactor?>(null) }
    var pending by remember { mutableStateOf<PendingRotationFactor?>(null) }
    var proof by remember { mutableStateOf<AdminTotpRotation.VerifiedReplacement?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun perform(failure: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    fun dismiss() {
        if (busy) return
        val old = selected
        val fresh = pending
        code = ""
        if (old != null && fresh != null) {
            perform("لغو کامل نشد. رمزساز قبلی حذف نشده است. دوباره تلاش کنید.") {
                rotation.abandon(old.id, fresh.id)
                pending = null
                onClose()
            }
        } else {
            onClose()
        }
    }

    LaunchedEffect(rotation) {
        perform("خواندن رمزسازها ممکن نشد. از اتصال و ورود امن مدیر مطمئن شوید.") {
            factors = rotation.verifiedFactors()
        }
    }

    Dialog(
        onDismissRequest = ::dismiss,
        properties = DialogProperties(dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(shape = RoundedCornerShape(18.dp), color = ArianaColors.Surface) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("تعویض رمزساز مدیر", style = ArianaTypography.CardTitle)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = ArianaColors.Error, style = ArianaTypography.Secondary) }
                val verified = proof
                val fresh = pending
                val old = selected
                when {
                    finished -> Text("رمزساز قبلی از حساب حذف شد. در ورود بعدی از رمزساز تازه استفاده کنید؛ تا آن زمان آن را از گوشی پاک نکنید.")
                    verified != null -> {
                        Text("رمزساز تازه تأیید شد. برای پایان، رمزساز قبلی را از حساب حذف کنید.")
                        Button(enabled = !busy, onClick = {
                            perform("وضعیت حذف تأیید نشد. رمزسازهای گوشی را پاک نکنید و دوباره بررسی کنید.") {
                                rotation.retirePrevious(verified)
                                finished = true
                            }
                        }) { Text("حذف رمزساز قبلی") }
                    }
                    fresh != null && old != null -> {
                        Text("در Google Authenticator روی + بزنید و «ورود کلید راه‌اندازی» را بزنید. نام حساب را «جهان نت تازه» و نوع کلید را «براساس زمان» بگذارید. کلید زیر را فقط در همان برنامه وارد کنید، سپس کد شش‌رقمی تازه را اینجا بزنید. رمزساز قبلی فعلاً فعال است.")
                        Text(fresh.setupKey, style = ArianaTypography.BodyMedium)
                        OutlinedTextField(
                            modifier = Modifier.testTag("admin_totp_replacement_code"),
                            value = code,
                            onValueChange = { value -> code = value.mapNotNull { it.digitToIntOrNull() }.joinToString("").take(6) },
                            shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("کد شش‌رقمی رمزساز تازه") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !busy,
                        )
                        Button(enabled = !busy && code.length == 6, onClick = {
                            val enteredCode = code
                            code = ""
                            perform("رمزساز تازه تأیید نشد؛ کد تازه و اتصال را بررسی کنید.") {
                                proof = rotation.verifyReplacement(old.id, fresh.id, enteredCode)
                                pending = null
                            }
                        }) { Text("تأیید رمزساز تازه") }
                    }
                    factors != null -> {
                        Text("رمزساز قبلی را انتخاب کنید. تا وقتی رمزساز تازه تأیید نشده، قبلی حذف نمی‌شود.")
                        if (factors.isNullOrEmpty()) Text("رمزساز تأییدشده‌ای برای تعویض پیدا نشد.")
                        factors.orEmpty().forEachIndexed { index, item ->
                            OutlinedButton(enabled = !busy, onClick = {
                                selected = item
                                perform("ساخت رمزساز تازه ممکن نشد. هیچ رمزساز فعال حذف نشده است.") {
                                    pending = rotation.start(item.id)
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("${index + 1}. ${item.label}") }
                        }
                    }
                    !busy -> TextButton(onClick = {
                        perform("خواندن رمزسازها ممکن نشد. اتصال را بررسی کنید.") {
                            factors = rotation.verifiedFactors()
                        }
                    }) { Text("دوباره بررسی کن") }
                }
                TextButton(enabled = !busy, onClick = ::dismiss) {
                    Text(if (fresh != null) "لغو راه‌اندازی" else "بستن")
                }
            }
        }
    }
}
