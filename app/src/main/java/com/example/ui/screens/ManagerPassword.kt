package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import com.example.domain.model.AuthErrorTranslator
import com.example.domain.model.validPersonalPassword
import com.example.ui.components.AppTextField
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
internal fun OwnerFirstLogin(onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("تعیین رمز شخصی مدیر", style = MaterialTheme.typography.titleLarge)
        PasswordForm(onExit)
        TextButton(onClick = onExit) { Text("بازگشت به ورود") }
    }
}

@Composable
internal fun ManagerPasswordSettings() {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) {
        Text(if (open) "بستن" else "تغییر رمز عبور مدیریت")
    }
    if (open) PasswordForm()
}

@Composable
private fun PasswordForm(onActivated: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppTextField(old, { old = it }, if (onActivated == null) "رمز فعلی" else "رمز اولیه", isPassword = true, testTag = "current_secret")
        AppTextField(next, { next = it }, "رمز شخصی جدید (حداقل ۶ نویسه)", isPassword = true, testTag = "new_secret")
        AppTextField(confirmation, { confirmation = it }, "تأیید رمز جدید", isPassword = true, testTag = "repeat_secret")
        Text("رمز طولانی و منحصربه‌فرد انتخاب کنید.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy && old.isNotEmpty() && old != next && validPersonalPassword(next) && next == confirmation,
            onClick = {
                busy = true
                val body = buildJsonObject { put("current_password",old); put("password",next) }
                scope.launch {
                    try {
                        JahanApi.request(HttpMethod.Post, "/api/auth/password/change", body)
                        old = ""; next = ""; confirmation = ""; message = "رمز شخصی تغییر کرد."
                        onActivated?.invoke()
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { message = AuthErrorTranslator.toDariMessage(e, "تغییر رمز تأیید نشد.") }
                    finally { busy = false }
                }
            }) { Text("ثبت رمز شخصی") }
        if (message.isNotEmpty()) Text(message)
    }
}
