package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.*
import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
internal fun ManagerPasskeyScreen(firstLogin: Boolean, onExit: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var personal by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (firstLogin) "فعال‌سازی حساب مدیر" else "تأیید ورود مدیر", style = MaterialTheme.typography.headlineSmall)
        Text("با اثر انگشت یا PIN قفل دستگاه، کلید ورود جهان‌نت را تأیید کنید.")
        if (firstLogin) {
            OutlinedTextField(current, { current = it }, shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("رمز موقت") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(personal, { personal = it }, shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("رمز شخصی جدید") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(confirmation, { confirmation = it }, shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("تکرار رمز شخصی") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        if (android.os.Build.VERSION.SDK_INT < 28) Text("تأیید کلید مدیر به Android 9 یا جدیدتر نیاز دارد؛ از مرورگر دستگاه دارای کلید استفاده کنید.")
        Button(enabled = !busy && android.os.Build.VERSION.SDK_INT >= 28, onClick = {
            if (android.os.Build.VERSION.SDK_INT < 28) return@Button
            if (firstLogin && (current.isBlank() || personal == current || personal.length < 12 || personal != confirmation)) {
                error = "رمز شخصی باید تازه، حداقل ۱۲ نویسه و با تکرار آن یکسان باشد."
                return@Button
            }
            busy = true
            error = ""
            scope.launch {
                try {
                    val credentials = CredentialManager.create(activity)
                    suspend fun post(path: String, data: JsonObject): JsonObject {
                        val response = JahanApi.request(HttpMethod.Post, "/api/auth/passkey/" + path, data)
                        return JahanApi.json.parseToJsonElement(response.data).jsonObject
                    }
                    var reply = post("begin", buildJsonObject {
                        if (firstLogin) { put("current_password", current); put("password", personal) }
                    })
                    if (reply["ceremony"]?.jsonPrimitive?.content == "register") {
                        val result = credentials.createCredential(activity, CreatePublicKeyCredentialRequest(reply.getValue("options").toString())) as CreatePublicKeyCredentialResponse
                        reply = post("register", JahanApi.json.parseToJsonElement(result.registrationResponseJson).jsonObject)
                    }
                    check(reply["ceremony"]?.jsonPrimitive?.content == "authenticate")
                    val option = GetPublicKeyCredentialOption(reply.getValue("options").toString())
                    val result = credentials.getCredential(activity, GetCredentialRequest(listOf(option))).credential as PublicKeyCredential
                    JahanApi.completePasskey(JahanApi.json.parseToJsonElement(result.authenticationResponseJson).jsonObject)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: androidx.credentials.exceptions.NoCredentialException) {
                    error = "کلید جهان‌نت در این دستگاه پیدا نشد؛ از دستگاه دارای همان کلید استفاده کنید."
                } catch (_: Exception) {
                    error = "تأیید کامل نشد. قفل دستگاه، کلید ورود و اتصال به جهان‌نت را بررسی کنید."
                } finally { busy = false }
            }
        }) { Text(if (busy) "در حال تأیید…" else "تأیید با دستگاه") }
        TextButton(onClick = onExit) { Text("خروج از حساب") }
    }
}
