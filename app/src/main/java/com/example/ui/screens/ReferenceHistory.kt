package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.example.R
import com.example.domain.model.AfghanPhoneUtils
import com.example.domain.model.LedgerType
import com.example.domain.model.ServiceType
import com.example.ui.ArianaAppUiState
import com.example.ui.components.TransactionRow
import java.util.Calendar
import java.util.Date
import java.text.DateFormat

@Composable
private fun DaySelector(title:String, value:Long?, change:(Long?)->Unit,modifier:Modifier) {
    val context=LocalContext.current
    Action(value?.let{DateFormat.getDateInstance().format(Date(it))}?:title,{
        val date=Calendar.getInstance()
        if(value!=null)date.timeInMillis=value
        val dialog=DatePickerDialog(context,{ _,year,month,day ->
            date.clear();date.set(year,month,day);change(date.timeInMillis)
        },date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))
        dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL,"پاک کردن"){ _,_-> change(null) }
        dialog.show()
    },modifier,Mist,MutedInk,8,38,Color(0xFFE0E1E4))
}

@Composable
internal fun HistoryPage(state:ArianaAppUiState,back:()->Unit,home:(()->Unit)?) {
    var number by rememberSaveable{mutableStateOf("")};var query by rememberSaveable{mutableStateOf("")}
    var start by rememberSaveable{mutableStateOf<Long?>(null)};var end by rememberSaveable{mutableStateOf<Long?>(null)}
    var findNumber by rememberSaveable{mutableStateOf("")};var findText by rememberSaveable{mutableStateOf("")}
    var first by rememberSaveable{mutableStateOf<Long?>(null)};var until by rememberSaveable{mutableStateOf<Long?>(null)}
    val recipients = remember(state.userOrders) {
        buildMap<String, String> {
            state.userOrders.filter { it.serviceType in setOf(ServiceType.MOBILE_RECHARGE, ServiceType.INTERNET_PACKAGE) }
                .forEach { order ->
                    put(order.orderNumber, order.recipientId)
                    put(order.id, order.recipientId)
                }
        }
    }
    val filtered=state.userLedger.filter{tx->
        (first?.let{tx.createdAtEpochMs>=it}?:true) && (until?.let{tx.createdAtEpochMs<it}?:true) &&
        (findNumber.isBlank() || (
            tx.type in setOf(LedgerType.ORDER_DEBIT, LedgerType.ORDER_REFUND) &&
                recipients[tx.referenceId]?.let { AfghanPhoneUtils.matchesHistoryNumber(it, findNumber) } == true
        )) &&
        (findText.isBlank()||listOf(tx.referenceId,tx.notes,tx.amountMinor.toString()).any{it.contains(findText,true)})
    }
    Column {
        ReferenceTop("تاریخچه",back,home)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start=24.ru,end=24.ru,top=24.ru,bottom=100.ru)){
            Label("جستجو از طریق تاریخ تراکنش",Modifier.fillMaxWidth(),16)
            Spacer(Modifier.height(16.ru))
            Row(horizontalArrangement=Arrangement.spacedBy(16.ru)){
                listOf(true,false).forEach{isStart->
                    val title=if(isStart)"تاریخ شروع" else "تاریخ پایان"
                    Column(Modifier.weight(1f)){
                        Label(title,Modifier.fillMaxWidth(),14,MutedInk);Spacer(Modifier.height(13.ru))
                        DaySelector(title,if(isStart)start else end,{if(isStart)start=it else end=it},Modifier.fillMaxWidth())
                    }
                }
            }
            Spacer(Modifier.height(16.ru));Entry(number,{number=it},"جستجو از طریق شماره تلفن")
            Spacer(Modifier.height(16.ru));Entry(query,{query=it},"جستجو از آدرس و مقادیر دیگر ...")
            Spacer(Modifier.height(16.ru))
            Action("جستجو",{
                findNumber=number.trim();findText=query.trim();first=start
                until=end?.let{Calendar.getInstance().apply{timeInMillis=it;add(Calendar.DAY_OF_MONTH,1)}.timeInMillis}
            },Modifier.fillMaxWidth(),radius=24,icon=R.drawable.af_search)
            Spacer(Modifier.height(16.ru))
            if(filtered.isEmpty())BlankResult(R.drawable.af_empty_history,206,172,
                Modifier.height(370.ru).background(Mist,RoundedCornerShape(16.ru)),top=92,gap=50)
            else filtered.forEach{TransactionRow(it)}
        }
    }
}

