package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.remote.JahanApi
import com.example.domain.model.*
import com.example.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.util.UUID

@Composable
internal fun CopyRecipient(order:Order) {
    val context=LocalContext.current
    val label=if(order.serviceType==ServiceType.GAME_TOPUP) "کپی شناسه" else "کپی شماره"
    IconButton(onClick={
        val data=ClipData.newPlainText(label,order.recipientId)
        if(android.os.Build.VERSION.SDK_INT>=33) data.description.extras=android.os.PersistableBundle().apply {
            putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE,true)
        }
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(data)
        if(android.os.Build.VERSION.SDK_INT<33) Toast.makeText(context,"کپی شد",Toast.LENGTH_SHORT).show()
    },enabled=order.recipientId.isNotBlank(),modifier=Modifier.testTag("copy_recipient_"+order.id)) {
        Icon(Icons.Outlined.ContentCopy,label,tint=CustomerBlue)
    }
}

@Composable
internal fun OrderCorrections(order:Order,done:()->Unit) {
    val source=LocalBusinessPages.current
    val scope=rememberCoroutineScope()
    var operation by remember(order) { mutableStateOf("") }
    val complete=order.status==OrderStatus.COMPLETED
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        TextButton(onClick={operation="edit"}) { Text("ویرایش سفارش") }
        if(complete) TextButton(onClick={operation="cancel"}) { Text("لغو و برگشت وجه",color=MaterialTheme.colorScheme.error) }
    }
    if(operation.isEmpty())return
    val edit=operation=="edit"
    var recipient by remember(order) { mutableStateOf(order.recipientId) }
    var notes by remember(order) { mutableStateOf(order.notes) }
    var amount by remember(order) { mutableStateOf(adminCatalogPriceText(order.priceMinor,order.currency)) }
    var reason by remember(order) { mutableStateOf("") }
    var error by remember(order) { mutableStateOf("") }
    var busy by remember(order) { mutableStateOf(false) }
    var review by remember(order) { mutableStateOf(false) }
    val id=remember(order,operation,recipient,notes,amount,reason){UUID.randomUUID().toString()}
    val minor=adminCatalogPrice(amount,order.currency)
    val target=if(order.serviceType==ServiceType.GAME_TOPUP) recipient.trim().takeIf { it.length in 5..128 }
        else if(recipient.trim()==order.recipientId) order.recipientId else AfghanPhoneUtils.tryNormalizeToE164(recipient)
    val valid=reason.isNotBlank() && (!edit || target!=null && minor!=null && minor>0 &&
        (minor!=order.priceMinor || target!=order.recipientId || notes!=order.notes))
    fun close(){if(!busy){if(review)review=false else operation=""}}
    AlertDialog(onDismissRequest={close()},title={Text(if(edit)"ویرایش سفارش" else "لغو و برگشت وجه")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(order.orderNumber+" · "+formatCurrencyAmount(order.priceMinor,order.currency))
            if(!review) {
                if(edit) {
                    AppTextField(recipient,{recipient=it.take(128)},"شماره یا شناسهٔ دریافت‌کننده")
                    AppTextField(amount,{amount=it},"مبلغ به "+order.currency.symbolLabel,keyboardType=KeyboardType.Decimal)
                    AppTextField(notes,{notes=it.take(2000)},"توضیحات سفارش",singleLine=false)
                }
                AppTextField(reason,{reason=it.take(500)},"دلیل تغییر",singleLine=false)
            } else {
                if(edit) {
                    Text("گیرنده: "+target)
                    Text("مبلغ جدید: "+formatCurrencyAmount(requireNotNull(minor),order.currency))
                    if(notes.isNotBlank()) Text(notes)
                }
                val delta=order.priceMinor-(if(edit)requireNotNull(minor) else 0L)
                Text("تغییر کیف پول: "+formatCurrencyAmount(delta,order.currency,true))
                Text(reason)
                if(complete) Text("این اصلاح مالی، خدمت تحویل‌شده به سیم‌کارت یا حساب بازی را پس نمی‌گیرد.")
            }
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }},
        confirmButton={TextButton(enabled=valid&&!busy,onClick={
            if(!review){review=true;return@TextButton}
            if(busy)return@TextButton
            busy=true
            val args=buildJsonObject {
                put("p_order_id",order.id);put("p_operation",operation)
                put("p_expected_updated",kotlin.time.Instant.fromEpochMilliseconds(order.updatedAtEpochMs).toString())
                put("p_price_minor",if(edit) JsonPrimitive(minor.toString()) else JsonNull)
                put("p_recipient",if(edit) JsonPrimitive(target) else JsonNull)
                put("p_notes",if(edit) JsonPrimitive(notes) else JsonNull)
                put("p_reason",reason.trim());put("p_key",id)
            }
            scope.launch {
                try {
                    val result=JahanApi.rpc(if(complete)"jahan_completed_order_change" else "jahan_open_order_change",args)
                    check(Json.parseToJsonElement(result.data).jsonPrimitive.content==id)
                    source?.invalidate()
                    operation=""
                    done()
                } catch(e:CancellationException){throw e}
                catch(_:Exception){error="تغییر تأیید نشد. وضعیت سفارش، مشخصات گیرنده و موجودی را بررسی کنید."}
                finally {busy=false}
            }
        }) {Text(if(review)"تأیید نهایی" else "بررسی تغییر")}},
        dismissButton={TextButton(enabled=!busy,onClick={close()}) {Text(if(review)"بازگشت" else "انصراف")}})
}
