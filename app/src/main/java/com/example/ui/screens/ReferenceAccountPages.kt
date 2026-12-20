package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
internal fun NativeReferenceModal(dismiss:()->Unit, body:@Composable ()->Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest=dismiss,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        val window=(androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        ReferenceFrame(Modifier.safeDrawingPadding().imePadding(),surface=Color.Transparent){body()}
    }
}

@Composable
internal fun ReferenceOverlay(dismiss:()->Unit, surface:Color=Color.White, content:@Composable ColumnScope.()->Unit) {
    BackHandler(onBack=dismiss)
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
        Box(Modifier.fillMaxSize().background(Color(0xB2000000)).clickable(onClick=dismiss).clearAndSetSemantics {})
        Column(Modifier.width(480.ru).heightIn(max=850.ru).clip(RoundedCornerShape(17.ru)).background(surface)
            .clickable(interactionSource=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication=null) { }
            .semantics { paneTitle="پنجره" }.verticalScroll(rememberScrollState()).padding(17.ru),content=content)
    }
}

@Composable
internal fun LoginPrompt(dismiss:()->Unit,login:()->Unit){
    ReferenceOverlay(dismiss) {
        androidx.compose.material3.Text("برای خرید وارد شوید", style = com.example.ui.theme.ArianaTypography.SectionHeading, color = CustomerInk)
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.Text("بعد از ورود می‌توانید همین بسته را بررسی کنید.",
            style = com.example.ui.theme.ArianaTypography.Secondary)
        Spacer(Modifier.height(20.dp))
        com.example.ui.components.PrimaryButton("ورود به حساب کاربری", login)
        androidx.compose.material3.TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.Text("بازگشت به فروشگاه", color = CustomerBlue)
        }
    }
}

@Composable
internal fun BlankResult(art:Int,artWidth:Int,artHeight:Int,modifier:Modifier=Modifier,top:Int=106,gap:Int=50){
    Column(modifier.fillMaxWidth().padding(top=top.ru),horizontalAlignment=Alignment.CenterHorizontally){
        Art(art,artWidth,artHeight)
        Spacer(Modifier.height(gap.ru))
        Label("موردی یافت نشد",color=MutedInk)
    }
}

@Composable
internal fun BalanceTexture(modifier:Modifier) {
    Image(androidx.compose.ui.res.painterResource(R.drawable.af_balance_pattern),null,modifier,
        alignment=Alignment.TopCenter,contentScale=androidx.compose.ui.layout.ContentScale.Crop)
}

@Composable
internal fun BalancePanel(currency:String,amount:String,empty:Boolean,modifier:Modifier=Modifier,eye:Boolean=false,
                          actions:(@Composable ()->Unit)?=null) {
    var hidden by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(16.ru)).background(ActionBlue)){
        BalanceTexture(Modifier.matchParentSize())
        Box(Modifier.fillMaxSize().padding(16.ru)){
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
            Row(Modifier.height(34.ru),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(20.ru)){
                Label("موجودی",color=Color.White)
                Row(Modifier.clip(CircleShape).background(Color(0xFF2343B1)).padding(horizontal=8.ru,vertical=4.ru),verticalAlignment=Alignment.CenterVertically){
                    Label(currency,size=14,color=Color.White,weight=FontWeight.Medium)
                    val icon=when(currency){"تومان"->R.drawable.af_toman;"افغانی"->R.drawable.af_afn;"دالر","دلار"->R.drawable.af_usd;else->null}
                    if(icon!=null){Spacer(Modifier.width(6.ru));Art(icon,18,14)}
                }
            }
            Spacer(Modifier.height(12.ru))
            Label(if(hidden)"••••" else if(empty)"کیف پول خالی میباشد" else amount,size=20,color=Color.White,weight=FontWeight.Bold)
        }
        if(eye) Box(Modifier.align(Alignment.TopEnd).size(32.ru).clickable {hidden=!hidden}.semantics {contentDescription="نمایش یا پنهان کردن موجودی"},contentAlignment=Alignment.Center){Art(R.drawable.af_eye_white,24)}
        if(actions!=null)Box(Modifier.align(Alignment.BottomCenter)){actions()}
        }
    }
}

@Composable
internal fun WalletOverview(currency:String,amount:String,empty:Boolean,charge:(()->Unit)?,exchange:(()->Unit)?,
                           bank:(()->Unit)?,filter:(()->Unit)?,back:()->Unit,home:(()->Unit)?,
                           transactions:@Composable ColumnScope.()->Unit) {
    Column {
        ReferenceTop("کیف پول من",back,home)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start=24.ru,end=24.ru,top=40.ru,bottom=24.ru)){
            BalancePanel(currency,amount,empty,Modifier.height(216.ru)){
                Row(horizontalArrangement=Arrangement.spacedBy(16.ru)){
                    Action("شارژ حساب",charge,Modifier.weight(1f),Color(0x80001A94),Color.White,10,74,Color(0xFF5069C0),R.drawable.af_charge_icon)
                    if(exchange!=null) Action("تبدیل موجودی",exchange,Modifier.weight(1f),Color(0x80001A94),Color.White,10,74,Color(0xFF5069C0),R.drawable.af_exchange_icon)
                }
            }
            Spacer(Modifier.height(16.ru))
            if(bank!=null) Action("کارتهای بانکی من",bank,Modifier.fillMaxWidth(),Mist,Ink,16,icon=R.drawable.af_bank_icon)
            Spacer(Modifier.height(16.ru))
            Row(verticalAlignment=Alignment.CenterVertically){Label("تراکنش ها",Modifier.weight(1f),14);Action("فیلتر",filter,Modifier.width(78.ru),Mist,Ink,24,icon=R.drawable.af_filter_icon)}
            transactions()
        }
    }
}

internal val menuItems=listOf("اطلاعات کاربر","سطح دسترسی","مشتریان","کارتهای بانکی من","معرفی دوستان","افراد معرفی شده","سفارش ها","تغییر پین کد","تغییر رمز عبور","همکاری با ما","درباره ما","پشتیبانی")
internal val menuIcons=listOf(R.drawable.af_menu_0,R.drawable.af_menu_1,R.drawable.af_menu_2,R.drawable.af_menu_3,R.drawable.af_menu_4,R.drawable.af_menu_5,
    R.drawable.af_menu_6,R.drawable.af_menu_7,R.drawable.af_menu_8,R.drawable.af_menu_9,R.drawable.af_menu_10,R.drawable.af_menu_11)
@Composable
internal fun AccountMenu(back:()->Unit,home:(()->Unit)?,action:(Int)->(()->Unit)?,more:@Composable ColumnScope.()->Unit={}) {
    Column {
        ReferenceTop("منو کاربر",back,home)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=24.ru,end=24.ru,top=24.ru,bottom=102.ru)){
            listOf(0..8,9..11).forEach{ group ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.ru)).background(Mist)){
                    group.forEach { i ->
                        val callback=action(i)
                        if(callback!=null) Row(Modifier.fillMaxWidth().height(64.ru).clickable(enabled=callback!=null,role=Role.Button){callback?.invoke()}.padding(horizontal=16.ru),verticalAlignment=Alignment.CenterVertically){
                            Art(menuIcons[i],24);Spacer(Modifier.width(12.ru));Label(menuItems[i],Modifier.weight(1f));Label("‹",size=18)
                        }
                    }
                }
                Spacer(Modifier.height(16.ru))
            }
            more()
        }
    }
}

@Composable
internal fun IdentityPage(username:String,name:String,back:()->Unit,home:(()->Unit)?) {
    Column(Modifier.fillMaxSize().background(com.example.ui.theme.ArianaColors.Background)) {
        CustomerHeader("پروفایل من", back) {
            if (home != null) androidx.compose.material3.TextButton(onClick = home) { androidx.compose.material3.Text("خانه", color = CustomerBlue) }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            CustomerGroup {
                Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.example.ui.components.ProfileAvatar(name, size = 64.dp)
                    androidx.compose.material3.Text(name, style = com.example.ui.theme.ArianaTypography.SectionHeading, color = CustomerInk)
                    if (username.isNotBlank()) {
                        HorizontalDivider(color = com.example.ui.theme.ArianaColors.Divider)
                        androidx.compose.material3.Text("نام کاربری", style = com.example.ui.theme.ArianaTypography.Caption)
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            androidx.compose.material3.Text(username, style = com.example.ui.theme.ArianaTypography.Body.copy(
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                        }
                    }
                }
            }
        }
    }
}

internal data class HomeStory(val title:String,val artwork:Int?,val click:(()->Unit)?)
@Composable
internal fun CustomerHome(name:String,role:String,tier:String?,avatar:@Composable ()->Unit,profile:()->Unit,
                          currency:String,amount:String,empty:Boolean, shortcuts:List<Pair<String,(()->Unit)?>>,
                          stories:List<HomeStory>,tiles:List<CatalogTile>,all:()->Unit,reports:(()->Unit)?=null,accounts:(()->Unit)?=null,
                          footer:@Composable ColumnScope.()->Unit={}) {
    Column {
        Row(Modifier.fillMaxWidth().height(56.ru).padding(horizontal=24.ru),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(40.ru).clip(CircleShape).clickable(onClick=profile)){avatar()}
            Column(Modifier.weight(1f).padding(start=8.ru).clickable(onClick=profile)){Label(name,size=16,weight=FontWeight.Bold);Label(role,size=12)}
            if(tier!=null) Label(tier,Modifier.clip(CircleShape).background(Color(0xFF22C55E)).padding(horizontal=8.ru,vertical=2.ru),13)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start=16.ru,end=16.ru,top=8.ru,bottom=100.ru)){
            BalancePanel(currency,amount,empty,Modifier.height(222.ru),eye=true){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround){
                    shortcuts.forEachIndexed { i,(name,click)->
                        Column(Modifier.clickable(enabled=click!=null,role=Role.Button){click?.invoke()},horizontalAlignment=Alignment.CenterHorizontally){
                            Box(Modifier.size(48.ru).clip(CircleShape).background(Color.White.copy(alpha=.10f)),contentAlignment=Alignment.Center){Art(listOf(R.drawable.af_wallet_action,R.drawable.af_withdraw_action,R.drawable.af_receipt_action)[i],24)}
                            Spacer(Modifier.height(5.ru));Label(name,size=14,color=Color.White)
                        }
                    }
                }
            }
            if(stories.isNotEmpty())Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top=24.ru,bottom=20.ru),horizontalArrangement=Arrangement.spacedBy(8.ru)){
                stories.forEach{story->Column(Modifier.clickable(enabled=story.click!=null){story.click?.invoke()},horizontalAlignment=Alignment.CenterHorizontally){
                    story.artwork?.let{Art(it,64)};Label(story.title,size=12)
                }}
            }
            if(stories.isNotEmpty() && reports==null && accounts==null)Spacer(Modifier.height(6.ru))
            if(reports!=null||accounts!=null){
                Row(Modifier.fillMaxWidth().padding(top=6.ru,bottom=16.ru),horizontalArrangement=Arrangement.spacedBy(16.ru)){
                    Action("گزارش های فروش",reports,Modifier.weight(1f),Mist,Ink,14)
                    Action("حسابداری",accounts,Modifier.weight(1f),radius=14)
                }
            }
            HorizontalDivider(color=Color(0xFFF0F0F0),thickness=1.ru)
            Column(Modifier.padding(horizontal=8.ru)){
                Row(Modifier.fillMaxWidth().height(56.ru),verticalAlignment=Alignment.CenterVertically){
                    Label("محصولات",Modifier.weight(1f),14)
                    Action("همهٔ خدمات",all,Modifier.width(90.dp),fill=Mist,ink=Ink,radius=16,height=24,fontSize=12)
                }
                tiles.chunked(3).forEachIndexed{rowIndex,row->
                    Row(horizontalArrangement=Arrangement.spacedBy(16.ru)){
                        row.forEach{tile->Column(Modifier.weight(1f).heightIn(min=if(rowIndex==0)106.ru else 130.ru).clip(RoundedCornerShape(16.ru)).background(Mist)
                            .clickable(enabled=tile.action!=null,role=Role.Button){tile.action?.invoke()}.padding(8.ru),horizontalAlignment=Alignment.CenterHorizontally){
                            Spacer(Modifier.height(8.ru));CatalogTileImage(tile,40)
                            Spacer(Modifier.height(16.ru));Label(tile.title,align=TextAlign.Center)
                        }}; repeat(3-row.size){Spacer(Modifier.weight(1f))}
                    };Spacer(Modifier.height(16.ru))
                }
            }
            footer()
        }
    }
}

