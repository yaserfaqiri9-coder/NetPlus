package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.remote.JahanApi
import com.example.domain.model.Currency
import com.example.domain.model.formatCurrencyAmount
import com.example.ui.components.AppTextField
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
internal fun CatalogSaleRate(enabled: Boolean, refresh: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }
    TextButton(onClick = { open=true; done=null }, enabled=enabled) { Text("نرخ تومان و سایر ارزها") }
    done?.let { Text(it,style=ArianaTypography.Secondary) }
    if (!open) return
    var source by remember { mutableStateOf(Currency.TOMAN) }
    var target by remember { mutableStateOf(Currency.AFN) }
    var base by remember(source,target) { mutableStateOf("") }
    var quote by remember(source,target) { mutableStateOf("") }
    var includeManual by remember(source,target) { mutableStateOf(false) }
    var preview by remember(source,target,base,quote,includeManual) { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val choices = Currency.entries.map { it.code to it.symbolLabel }
    val a = adminCatalogPrice(base,source)?.takeIf { it>0 }
    val b = adminCatalogPrice(quote,target)?.takeIf { it>0 }
    val snapshot = preview
    val rows = snapshot?.get("items")?.jsonArray
    val previous = snapshot?.get("previous") as? JsonArray
    fun pair(x:Long,y:Long) = formatCurrencyAmount(x,source)+" = "+formatCurrencyAmount(y,target)
    Dialog(onDismissRequest={ if (!busy) open=false }) {
        Surface(shape=MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("نرخ فروش بسته‌ها",style=ArianaTypography.SectionHeading)
                LazyColumn(Modifier.weight(1f,fill=false),verticalArrangement=Arrangement.spacedBy(10.dp),
                    contentPadding=PaddingValues(vertical=12.dp)) {
                    if (snapshot==null) {
                        item {
                            Text("مبلغی از ارز اصلی و معادل آن را به ارز مشتری وارد کنید. نرخ فقط در همین جهت اعمال می‌شود.",style=ArianaTypography.Secondary)
                            CatalogChoice("ارز اصلی",choices,source.code,!busy,"rate_source") {
                                source=Currency.fromCode(it)
                                if(source==target) target=Currency.entries.first { c -> c!=source }
                            }
                            CatalogChoice("ارز مشتری",choices.filter { it.first!=source.code },target.code,!busy,"rate_target") {
                                target=Currency.fromCode(it)
                            }
                            if (source == Currency.TOMAN && target == Currency.AFN) {
                                CatalogToggle("قیمت‌های دستی افغانی را هم به نرخ تومان وصل کن", includeManual, !busy) { includeManual = it }
                                Text("فقط بسته‌های دارای قیمت مستقل تومان محاسبه می‌شوند. قیمت‌های وابسته به ارز دیگری حفظ می‌شوند.", style=ArianaTypography.Secondary)
                            }
                            AppTextField(base,{ if(!busy) base=it },"مبلغ به "+source.symbolLabel,keyboardType=KeyboardType.Decimal,testTag="rate_base")
                            AppTextField(quote,{ if(!busy) quote=it },"معادل به "+target.symbolLabel,keyboardType=KeyboardType.Decimal,testTag="rate_quote")
                        }
                    } else if (rows!=null && a!=null && b!=null) {
                        item {
                            if(previous!=null) Text("نرخ قبلی  "+pair(previous[0].jsonPrimitive.long,previous[1].jsonPrimitive.long),style=ArianaTypography.Secondary)
                            Text("نرخ جدید  "+pair(a,b),style=ArianaTypography.CardTitle)
                            Text("این نرخ برای "+rows.size+" بستهٔ فعال و بسته‌های تک‌قیمتی جدید اعمال می‌شود. " + if (includeManual) "قیمت دستی افغانی ردیف‌های زیر جایگزین می‌شود." else "قیمت‌های دستی تغییر نمی‌کنند.",style=ArianaTypography.Secondary)
                        }
                        items(rows, key={it.jsonObject.getValue("id").jsonPrimitive.content}) { item ->
                            val row=item.jsonObject
                            Text(row.getValue("title").jsonPrimitive.content,style=ArianaTypography.CardTitle)
                            Text("قیمت قبلی  " + formatCurrencyAmount(row.getValue("old").jsonPrimitive.long,target),style=ArianaTypography.Secondary)
                            val price=row.getValue("to").jsonPrimitive.long
                            Text(if(price==0L) "کمتر از یک واحد پولی، فروش غیرفعال" else pair(row.getValue("from").jsonPrimitive.long,price),style=ArianaTypography.Secondary)
                        }
                    }
                }
                error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                Button(enabled=enabled && !busy && a!=null && b!=null, modifier=Modifier.fillMaxWidth(),onClick={
                    if (a==null || b==null || busy) return@Button
                    busy=true
                    error=null
                    scope.launch {
                        try {
                            val token=snapshot?.get("preview")?.jsonPrimitive?.content.orEmpty()
                            val reply=Json.parseToJsonElement(JahanApi.rpc(if (includeManual) "admin_toman_sale_rate" else "admin_catalog_sale_rate",buildJsonObject {
                                put("p_source",source.code);put("p_target",target.code)
                                put("p_base",a.toString());put("p_quote",b.toString());put("p_preview",token)
                            }).data).jsonObject
                            if(snapshot==null) {
                                check(reply.getValue("preview").jsonPrimitive.content.isNotBlank() && reply["items"] is JsonArray)
                                preview=reply
                            } else {
                                check(token.isNotBlank() && reply.getValue("applied").jsonPrimitive.content==token)
                                done="نرخ فروش ذخیره شد. تعداد بسته‌ها: "+reply.getValue("count").jsonPrimitive.int
                                refresh()
                                open=false
                            }
                        } catch(e:CancellationException) { throw e }
                        catch(_:Exception) {
                            error=if(snapshot==null) "پیش‌نمایش دریافت نشد. اتصال و دسترسی مدیر را بررسی کنید." else "نتیجه تأیید نشد. قیمت‌ها را دوباره بررسی کنید."
                            preview=null
                        } finally { busy=false }
                    }
                }) { Text(if(busy) "لطفاً صبر کنید" else if(snapshot==null) "بررسی قیمت‌ها" else "تأیید نرخ و اعمال قیمت‌ها") }
                TextButton(enabled=!busy,onClick={ if(snapshot!=null) preview=null else open=false }) { Text(if(snapshot==null) "بستن" else "ویرایش نرخ") }
            }
        }
    }
}
