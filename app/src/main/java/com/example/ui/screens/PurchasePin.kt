package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.example.R
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.ui.navigation.*
import com.example.ui.theme.JahanFontFamily
import coil.compose.AsyncImage

import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal data class PurchaseReview(val title: String, val face: String, val debit: String, val recipient: String, val customer: String = "", val sender: String = "", val customerId: String = "")

@Composable internal fun PurchasePin(review: PurchaseReview, network: TelecomProvider?, dismiss: () -> Unit, confirm: (String) -> Unit) {
    var setup by remember { mutableStateOf<Boolean?>(null) }
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            setup=!Json.parseToJsonElement(JahanApi.request(HttpMethod.Get,"/api/purchase-pin").data).jsonObject.getValue("configured").jsonPrimitive.boolean
        } catch(e:CancellationException){ throw e }
        catch(_:Exception){ message="وضعیت پین دریافت نشد. اتصال و نسخهٔ سرور را بررسی کنید." }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!busy) dismiss() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        PurchasePanel(review, network, pin, { pin = it }, setup, busy, message,
            canSubmit = !busy && setup != null && pin.length == 4 && (setup == false || pin == again && password.isNotEmpty()),
            dismiss = dismiss, recover = { setup = true; pin = ""; message = "" },
            extra = {
                AppTextField(again,{again=AfghanPhoneUtils.toAsciiDigits(it).filter(Char::isDigit).take(4)},"تکرار پین",isPassword=true,keyboardType=KeyboardType.NumberPassword)
                AppTextField(password,{password=it},"رمز ورود خودتان",isPassword=true,keyboardType=KeyboardType.Password)
            }, submit = {
            if (setup == false && !busy) {
                busy = true
                confirm(pin)
                pin = ""
            } else if (setup == true && !busy) {
                busy=true
                scope.launch {
                    try {
                        JahanApi.request(HttpMethod.Post,"/api/purchase-pin",buildJsonObject{put("pin",pin);put("confirmation",again);put("password",password)})
                        pin="";again="";password="";setup=false;message="پین ذخیره شد. برای خرید دوباره آن را وارد کنید."
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){message="ذخیره نشد. رمز ورود و اتصال را بررسی کنید یا کمی بعد تلاش کنید."}
                    finally{busy=false}
                }
            }
        })
    }
}

@Composable internal fun PurchasePanel(review: PurchaseReview, network: TelecomProvider?, pin: String,
    change: (String) -> Unit, setup: Boolean?, busy: Boolean, message: String, canSubmit: Boolean,
    dismiss: () -> Unit, recover: () -> Unit, extra: @Composable () -> Unit, submit: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x7514181e)).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(.81f).padding(vertical = 12.dp).clip(RoundedCornerShape(26.dp))
            .background(Color.White).verticalScroll(rememberScrollState()).padding(22.dp)) {
            Row(Modifier.fillMaxWidth().background(Color(0xffedf7ff),RoundedCornerShape(16.dp))
                .border(1.dp,Color(0xffb9dfff),RoundedCornerShape(16.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.Start,verticalAlignment = Alignment.CenterVertically) {
                if (network != null) NetworkArt(referenceProviderArtwork(network.code), com.example.data.remote.catalogArtworkUrl(network.logoKey),
                    Modifier.size(43.dp).shadow(5.dp,CircleShape).background(Color.White).padding(4.dp))
                Column {
                    CustomerLabel(review.title,bold = true)
                    if (network != null) CustomerLabel(network.persianName,Modifier.background(Color(0xffedf3fe),RoundedCornerShape(7.dp))
                        .padding(10.dp,2.dp),11,color = Color(0xff5765af))
                }
            }
            Column(Modifier.padding(vertical = 9.dp).fillMaxWidth().shadow(1.5.dp,RoundedCornerShape(10.dp), spotColor = Color(0xff5b7188))
                .background(Color.White).border(1.dp,Color(0xffe9ecf1),RoundedCornerShape(10.dp)).padding(14.dp)) {
                if (review.customer.isNotBlank()) InfoLine("نام مشتری", review.customer, true)
                if (review.sender.isNotBlank()) InfoLine("ثبت‌کننده", review.sender, true)
                InfoLine("مقدار خدمت",review.face,true)
                HorizontalDivider(Modifier.padding(vertical = 7.dp), color = Color(0xffeeeeee))
                InfoLine("برداشت کیف پول",review.debit,true,PriceGreen)
            }
            val destination = review.recipient
            val displayNumber = if (network != null && destination.matches(Regex("[+]937[0-9]{8}")))
                "0" + destination.drop(3) else destination
            InfoLine("گیرنده",displayNumber,true)
            if (review.customerId.isNotBlank()) InfoLine("شناسه مشتری", review.customerId, true)
            if (setup != null) {
                BasicTextField(pin, { change(AfghanPhoneUtils.toAsciiDigits(it).filter { d -> d in '0'..'9' }.take(4)) },
                    Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp).fillMaxWidth(.59f)
                        .shadow(2.dp,RoundedCornerShape(14.dp), spotColor = Color(0xff5b7188)).background(Color.White)
                        .border(1.dp,Color(0xffe2e6ed),RoundedCornerShape(14.dp)).padding(7.dp)
                        .testTag("purchase_pin").semantics { contentDescription = "پین چهاررقمی" },
                    enabled = !busy, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = customerStyle().copy(textAlign = TextAlign.Center, textDirection = TextDirection.Ltr),
                    decorationBox = { input ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CustomerLabel(if (setup) "تعیین پین خرید" else "پین خرید")
                            input()
                        }
                    })
                if (setup) extra()
            } else if (message.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotBlank()) CustomerLabel(message)
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                val shape = RoundedCornerShape(13.dp)
                Box(Modifier.weight(1.5f).heightIn(min = 47.dp).clip(shape).background(Brush.horizontalGradient(
                    listOf(Color(0xff60b86a),Color(0xff389e47)))).clickable(canSubmit,role = Role.Button,onClick = submit),
                    contentAlignment = Alignment.Center) { CustomerLabel(if (setup == true) "ذخیره پین" else "تأیید",color = Color.White) }
                Box(Modifier.weight(1f).heightIn(min = 47.dp).border(1.dp,Color(0xffdddddd),shape)
                    .clickable(!busy,role = Role.Button,onClick = dismiss),contentAlignment = Alignment.Center) { CustomerLabel("لغو") }
            }
            if (setup == false) CustomerLabel("تغییر یا بازیابی پین با رمز ورود",Modifier.align(Alignment.CenterHorizontally)
                .clickable(!busy,onClick = recover).padding(top = 14.dp),12,color = Color(0xff637994),align = TextAlign.Center)
        }
    }
}
