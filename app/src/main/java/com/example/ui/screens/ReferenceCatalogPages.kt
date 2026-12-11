package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.example.R

internal data class CatalogTile(val title:String, val artwork:Int?, val imageUrl:String?=null, val action:(()->Unit)?=null)
@Composable internal fun CatalogTileImage(tile:CatalogTile,size:Int) {
    if(tile.imageUrl != null) coil.compose.AsyncImage(tile.imageUrl,tile.title,Modifier.size(size.ru),contentScale=androidx.compose.ui.layout.ContentScale.Fit)
    else tile.artwork?.let{Art(it,size)}
}
internal data class CatalogGroup(val title:String,val tiles:List<CatalogTile>)

@Composable
internal fun CategoryPage(groups:List<CatalogGroup>, loading:Boolean, back:()->Unit, home:(()->Unit)?,
                          international:(()->Unit)?, scroll:ScrollState=rememberScrollState(), bottomSpace:Int=100, refresh:(()->Unit)?=null) {
    Column {
        ReferenceTop("دسته بندی ها",back,home)
        if(refresh!=null) androidx.compose.material3.TextButton(onClick=refresh){Label("تازه‌سازی خدمات")}
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start=24.ru,end=24.ru,top=24.ru,bottom=bottomSpace.ru)) {
            if (international != null) Row(Modifier.fillMaxWidth().height(104.ru).clip(RoundedCornerShape(24.ru)).background(Color(0xFF3356C9))
                .clickable(enabled=international!=null){international?.invoke()}.padding(20.ru),verticalAlignment=Alignment.CenterVertically) {
                Art(R.drawable.af_international,64);Column(Modifier.weight(1f).padding(start=16.ru)){
                    Label("بسته‌های بین الملل",size=16,color=Color.White,weight=FontWeight.Bold)
                    Spacer(Modifier.height(8.ru));Label("مشاهده خدمات بین‌المللی",size=13,color=Color.White)
                };Label("‹",color=Color.White)
            }
            if(loading){
                Box(Modifier.fillMaxWidth().height(106.ru),contentAlignment=Alignment.Center){CircularProgressIndicator(Modifier.size(22.ru),color=ActionBlue,strokeWidth=3.ru)}
                Label("در حال بارگذاری ...",Modifier.fillMaxWidth().padding(top=42.ru),12,MutedInk,align=TextAlign.Center)
            }
            groups.forEachIndexed { index, group ->
                if(index>0)Spacer(Modifier.fillMaxWidth().height(1.ru).background(Color(0xFFF0F0F0)))
                Label(group.title,Modifier.padding(top=20.ru,bottom=28.ru),16,Ink,FontWeight.Bold)
                group.tiles.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.ru)){
                        row.forEach { tile ->
                            Column(Modifier.weight(1f).clickable(enabled=tile.action!=null,role=Role.Button){tile.action?.invoke()},horizontalAlignment=Alignment.CenterHorizontally) {
                                Box(Modifier.size(111.ru).clip(RoundedCornerShape(20.ru)).background(Mist),contentAlignment=Alignment.Center){
                                    CatalogTileImage(tile,60)
                                }
                                Label(tile.title,Modifier.width(111.ru).padding(top=8.ru),align=TextAlign.Center)
                            }
                        }
                        repeat(4-row.size){Spacer(Modifier.weight(1f))}
                    }
                    Spacer(Modifier.height(26.ru))
                }
            }
        }
    }
}

internal data class CarrierOption(val name:String,val artwork:Int?,val selected:Boolean,val action:()->Unit, val alreadyMuted:Boolean=false)
@Composable
internal fun OperatorPage(operators:List<CarrierOption>,phone:String,change:(String)->Unit, back:()->Unit,home:(()->Unit)?,show:(()->Unit)?) {
    Box(Modifier.fillMaxSize()) {
        Column {
            ReferenceTop("بسته اینترنت / تلفن",back,home)
            Column(Modifier.fillMaxWidth().padding(24.ru)){
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(15.ru)){
                    operators.forEach { op ->Box(Modifier.width(94.ru).clickable(role=Role.RadioButton,onClick=op.action),contentAlignment=Alignment.Center){
                        if(op.artwork!=null) Art(op.artwork,94,62,op.name,Modifier.alpha(if(op.selected||op.alreadyMuted)1f else .20f)) else Label(op.name)
                    }}
                }
                Spacer(Modifier.height(32.ru))
                Entry(phone,change,"لطفا شماره تلفن خود را وارد کنید",floating=true,ltr=true,height=58,keyboard=KeyboardType.Phone)
            }
        }
        Action("مشاهده محصولات",show,Modifier.align(Alignment.BottomCenter).padding(start=24.ru,end=24.ru,bottom=80.ru).fillMaxWidth())
    }
}

internal data class ReferenceOffer(val title:String,val artwork:Int?,val buy:String?,val sale:String?,val currency:String,val select:(()->Unit)?, val description:String="", val imageUrl:String?=null)
@Composable
internal fun OffersPage(title:String,tabs:List<String>,selected:Int,pick:(Int)->Unit,offers:List<ReferenceOffer>,back:()->Unit,home:(()->Unit)?) {
    Column {
        ReferenceTop(title,back,home)
        Row(Modifier.padding(start=16.ru,end=16.ru,top=24.ru).height(36.ru).background(Mist).padding(2.ru),horizontalArrangement=Arrangement.spacedBy(2.ru)){
            tabs.forEachIndexed { i,name ->
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.ru)).background(if(i==selected)ActionBlue else Color.White)
                    .clickable(role=Role.Tab){pick(i)},contentAlignment=Alignment.Center){
                    Label(name,size=12,color=if(i==selected)Color.White else MutedInk,weight=if(i==selected)FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        androidx.compose.foundation.lazy.LazyColumn(contentPadding=PaddingValues(start=24.ru,end=24.ru,top=8.ru,bottom=24.ru),verticalArrangement=Arrangement.spacedBy(16.ru)){
            if(offers.isEmpty())item{Label("بسته‌ای یافت نشد",Modifier.fillMaxWidth(),align=TextAlign.Center)}
            items(offers.size){ index ->
                val offer=offers[index]
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.ru)).background(Mist)
                    .clickable(enabled=offer.select!=null){offer.select?.invoke()}.padding(16.ru)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        if(offer.imageUrl!=null) coil.compose.AsyncImage(offer.imageUrl,offer.title,Modifier.size(38.dp)) else offer.artwork?.let{Art(it,30);Spacer(Modifier.width(8.ru))}
                        Label(offer.title,size=14,weight=FontWeight.Medium)
                    }
                    if(offer.description.isNotBlank())Label(offer.description,size=14)
                    Spacer(Modifier.height(8.ru))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.ru)).background(Color.White).padding(horizontal=8.ru)){
                        listOf(Triple("قیمت خرید",offer.buy,Color(0xFFDA0000)),Triple("قیمت فروش",offer.sale,Color(0xFF009F75))).forEachIndexed{ i,(label,price,color)->
                            if(price!=null){
                                if(i>0&&offer.buy!=null)Spacer(Modifier.fillMaxWidth().height(1.ru).background(Color(0xFFF0F0F0)))
                                Row(Modifier.height(36.ru),verticalAlignment=Alignment.CenterVertically){
                                    Art(if(i==0)R.drawable.af_buy else R.drawable.af_sell,16);Spacer(Modifier.width(4.ru))
                                    Label(label,Modifier.weight(1f),14,color);Label(price,size=16,color=color,weight=FontWeight.Bold)
                                    Spacer(Modifier.width(3.ru));Label(offer.currency,size=14)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TypeDialog(back:()->Unit,telephone:(()->Unit)?=null,ok:()->Unit){
    var selected by remember{mutableIntStateOf(-1)}
    ReferenceOverlay(back,Mist){
        Label("نوع شارژ خود را انتخاب کنید",weight=FontWeight.Medium);Spacer(Modifier.height(32.ru))
        Row(horizontalArrangement=Arrangement.spacedBy(24.ru)){
            listOf("اینترنت","تلفن").forEachIndexed{i,s->Action(s,if(i==0 || telephone!=null)({selected=i}) else null,Modifier.weight(1f),if(selected==i)Color(0xFFE5E9F8) else Mist,ActionBlue,18,64,ActionBlue,if(i==0)R.drawable.af_internet_type else R.drawable.af_phone_type)}
        };Spacer(Modifier.height(24.ru));Action("تایید خرید",if(selected==1)telephone else ok,Modifier.fillMaxWidth(),radius=28)
    }
}

