package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import com.example.ui.components.AppTextField
import com.example.ui.components.PrimaryButton
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
internal fun ManagerPasswordSettings(){
    val scope=rememberCoroutineScope()
    var mode by remember{mutableStateOf(0)}
    var primary by remember{mutableStateOf("")}
    var second by remember{mutableStateOf("")}
    var next by remember{mutableStateOf("")}
    var confirmation by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    fun choose(value:Int){primary="";second="";next="";confirmation="";message="";mode=if(mode==value)0 else value}
    if (mode == 0) {
        AdminPanelGroup {
            AdminPanelRow("تغییر رمز اصلی", Icons.Outlined.Lock) { choose(1) }
            HorizontalDivider(color = ArianaColors.Divider)
            AdminPanelRow("تغییر رمز امنیتی دوم", Icons.Outlined.Key) { choose(2) }
        }
        Text("برای هر مرحله یک رمز مستقل انتخاب کنید.", style = ArianaTypography.Secondary)
        if (message.isNotEmpty()) Text(message, style = ArianaTypography.BodyMedium)
        return
    }
    val close: () -> Unit = { if (!busy) choose(mode) }
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn
    )) {
        Column(Modifier.fillMaxSize().background(ArianaColors.Background).systemBarsPadding().imePadding()) {
        AdminPanelHeader(if (mode == 1) "تغییر رمز اصلی" else "تغییر رمز امنیتی دوم", close)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("رمز جدید باید حداقل ۱۲ حرف داشته باشد و با هر دو رمز فعلی متفاوت باشد.", style = ArianaTypography.Secondary)
        ManagerSecretField(primary, "رمز اصلی فعلی", busy) { primary = it }
        ManagerSecretField(second, "رمز امنیتی دوم فعلی", busy) { second = it }
        ManagerSecretField(next, if (mode == 1) "رمز اصلی جدید" else "رمز امنیتی دوم جدید", busy) { next = it }
        ManagerSecretField(confirmation, "تکرار رمز جدید", busy) { confirmation = it }
        if (message.isNotEmpty()) Text(message, color = ArianaColors.Error)
        val ready=primary.isNotBlank()&&second.length>=12&&next.length>=12&&next.toByteArray(Charsets.UTF_8).size<=72&&next==confirmation&&next!=primary&&next!=second
        PrimaryButton(text="تأیید تغییر رمز",enabled=!busy&&ready,isLoading=busy,onClick={
            busy=true;message=""
            scope.launch{
                try{
                    if(mode==1)JahanApi.request(HttpMethod.Post,"/api/auth/password/change",buildJsonObject{put("current_password",primary);put("second_password",second);put("password",next)})
                    else JahanApi.completeManagerSecondary("change",buildJsonObject{put("current_password",primary);put("current_second_password",second);put("second_password",next)})
                    primary="";second="";next="";confirmation="";mode=0;message="رمز تغییر کرد؛ نشست‌های دیگر باطل شدند."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){message=managerSecretError(e);second=""}
                finally{busy=false}
            }
        })
        }
        }
    }
}

@Composable
private fun ManagerSecretField(value: String, title: String, busy: Boolean, update: (String) -> Unit) {
    // Keep the accessible label attached to its editable field, including on small displays.
    OutlinedTextField(
        value = value, onValueChange = update, enabled = !busy,
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(title) },
        shape = JahanStyle.ControlShape,
        colors = JahanStyle.fieldColors(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Password
        ),
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
    )
}
