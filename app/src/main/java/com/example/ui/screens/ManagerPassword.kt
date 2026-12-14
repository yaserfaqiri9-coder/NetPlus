package com.example.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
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
internal fun ManagerPasswordSettings() {
    val activity = LocalActivity.current ?: return
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var old by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    TextButton(enabled = !busy, onClick = {
        old = ""; next = ""; confirmation = ""; message = ""; open = !open
    }) { Text(if (open) "بستن" else "تغییر رمز مدیر") }
    if (open) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(old, { old = it }, label = { Text("رمز فعلی") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(next, { next = it }, label = { Text("رمز جدید") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(confirmation, { confirmation = it }, label = { Text("تکرار رمز جدید") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(enabled = !busy && old.isNotEmpty() && old != next && next.length >= 12 && next == confirmation, onClick = {
            busy = true
            scope.launch {
                try {
                    val begin = JahanApi.request(HttpMethod.Post, "/api/auth/passkey/password/begin", buildJsonObject {
                        put("current_password",old); put("password",next)
                    })
                    val options = JahanApi.json.parseToJsonElement(begin.data).jsonObject.getValue("options")
                    val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(options.toString())))
                    val proof = CredentialManager.create(activity).getCredential(activity,request).credential as PublicKeyCredential
                    JahanApi.request(HttpMethod.Post,"/api/auth/passkey/password/finish",
                        JahanApi.json.parseToJsonElement(proof.authenticationResponseJson).jsonObject)
                    old = ""; next = ""; confirmation = ""; open = false; message = "رمز شخصی تغییر کرد."
                } catch (e: CancellationException) { throw e }
                catch (_: androidx.credentials.exceptions.NoCredentialException) { message = "کلید جهان‌نت در این دستگاه موجود نیست؛ از دستگاه دارای کلید استفاده کنید." }
                catch (_: Exception) { message = "تغییر رمز تأیید نشد." }
                finally { busy = false }
            }
        }) { Text("تأیید با دستگاه") }
    }
    if (message.isNotEmpty()) Text(message)
}
