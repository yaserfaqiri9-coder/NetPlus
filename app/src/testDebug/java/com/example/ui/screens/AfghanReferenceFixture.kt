package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.example.R
import com.example.ui.ArianaAppUiState

// The historical 2047 design fixture still exercises this extra step.
// Real customers now proceed directly from their network to the offers.
@Composable
private fun TypeDialog(back: () -> Unit, ok: () -> Unit) {
    var selected by remember { mutableStateOf(false) }
    ReferenceOverlay(back, Mist) {
        Label("نوع شارژ خود را انتخاب کنید", weight = FontWeight.Medium)
        Spacer(Modifier.height(32.ru))
        Action("اینترنت", { selected = true }, Modifier.fillMaxWidth(), if (selected) Color(0xFFE5E9F8) else Mist,
            ActionBlue, 18, 64, ActionBlue, R.drawable.af_internet_type)
        Spacer(Modifier.height(24.ru))
        Action("تایید خرید", if (selected) ok else null, Modifier.fillMaxWidth(), radius = 28)
    }
}

private val iran=CatalogTile("بسته اینترنت",R.drawable.af_iran,null)
private val afghan=CatalogTile("بسته انترنت افغانستان",R.drawable.af_afghanistan,null)
private val game=CatalogTile("یوسی پابجی موبایل تخفیف دار🌵",R.drawable.af_pubg,null)
private val homeTiles=listOf(iran,iran.copy(title="خرید شارژ"),CatalogTile("پرداخت قبض",R.drawable.af_bill,null),afghan,afghan.copy(title="کریدیت افغانستان"),game)
private val groups=listOf(CatalogGroup("اپراتور ایران",homeTiles.take(3)),CatalogGroup("شبکه های افغانستان",homeTiles.slice(3..4)),
    CatalogGroup("شبکه های اجتماعی",listOf(game,CatalogTile("الماس ایمو تخفیف",R.drawable.af_imo,null),CatalogTile("الماس متیک فورج",R.drawable.af_emblem,null))),
    CatalogGroup("محصولات دیگر",listOf("الماس ایمو با شماره","الماس ایمو با آیدی","هپی افغانستان و ایران ↔ HAPİ ᴬᶠᴵᴿ","هپی ترکیه وغیره ↔ Hapiᵀᴿᴰᴱ","ترکسیل","ترک تلکام","ودافون","کریدیت ترکیه").zip(
        listOf(R.drawable.af_imo_phone,R.drawable.af_imo_id,R.drawable.af_hapi,R.drawable.af_hapi_tr,R.drawable.af_turkcell,R.drawable.af_turktelekom,R.drawable.af_vodafone,R.drawable.af_turkey)).map{CatalogTile(it.first,it.second,null)}))
private val stories=listOf("کانال واتساپ","آپدیت جدید","ارسال فیش","حسابداری آنلاین","ثبت مشتری","ثبت حواله","ارتقاع سطح").zip(listOf(R.drawable.af_story_0,R.drawable.af_story_1,R.drawable.af_story_2,R.drawable.af_story_3,R.drawable.af_story_4,R.drawable.af_story_5,R.drawable.af_story_6))
private val reportHomeStories=listOf(R.drawable.af_report_story_0,R.drawable.af_report_story_1,R.drawable.af_report_story_2,
    R.drawable.af_report_story_3,R.drawable.af_report_story_4,R.drawable.af_report_story_5,R.drawable.af_report_story_6)
private val offerData=listOf(Triple("۴ جی بی انترنت هفته وار 🌍","۱۹۲","۱۹۶"),Triple("۲.۵ جی بی انترنت هفته وار R🌍","۱۳۸","۱۴۰"),
    Triple("۹۰۰ ام بی انترنت ماهانهR🌍","۹۵","۹۷"),Triple("۱ جی بی انترنت ماهانه R🌍","۱۰۰","۱۰۲"),Triple("۱.۲ جی بی انترنت ماهانه R🌍","۱۱۶","۱۱۹"),Triple("۱.۵ جی بی انترنت ماهانه R🌍",null,null))

@Composable
internal fun ReferenceScenario(initial:Int,visible:(Int)->Unit={}) {
    var page by remember(initial){mutableIntStateOf(initial)}
    fun go(id:Int){page=id;visible(id)}
    val parent=when(page){2047->2046;2049->2048;2051,2052->2050;2061->2060;2063->2062;else->page}
    val back={go(when(parent){2048->2046;2044,2045,2046->2043;2066,2058,2059->2065;else->2064})}
    val home={go(2064)}
    ReferenceFrame {
        Box(Modifier.fillMaxSize().then(if(page!=parent)Modifier.blur(4.ru) else Modifier)) {
            when(parent) {
                2039,2040 -> RegisterFixture {go(2041)}
                2041 -> WelcomePage({go(2050)},{go(2039)},{go(2042)},R.drawable.af_welcome_logo,"افغان تلکام")
                2042,2043,2053 -> {
                    val offset=with(LocalDensity.current){600.ru.roundToPx()}
                    val scroll=key(parent){rememberScrollState(if(parent==2053)offset else 0)}
                    val catalog=if(parent==2053)groups.dropLast(1)+groups.last().copy(tiles=groups.last().tiles+List(4){CatalogTile("",null,null)}) else groups
                    CategoryPage(if(parent==2042)emptyList() else catalog.map{group->group.copy(tiles=group.tiles.map{it.copy(action={go(2044)})})},
                        parent==2042,back,home,{go(2043)},scroll)
                }
                2044,2045,2046->{
                    var text by remember(parent){mutableStateOf(mapOf(2044 to "0780000000",2045 to "0700000000",2046 to "0790000000").getValue(parent))}
                    val names=listOf("اتصالات","سلام","روشن","افغان بیسیم","ATOMA")
                    var pick by remember(parent){mutableIntStateOf(mapOf(2044 to 0,2045 to 3,2046 to 2).getValue(parent))}
                    OperatorPage(names.mapIndexed{i,name->CarrierOption(name,listOf(R.drawable.af_operator_0,R.drawable.af_operator_1,R.drawable.af_operator_2,R.drawable.af_operator_3,R.drawable.af_operator_4)[i],i==pick,{pick=i},i==1||i==4)},
                        text,{text=it},back,home,{go(2047)})
                }
                2048->{
                    var tab by remember{mutableIntStateOf(0)}
                    val prices=offerData.filter{tab==0||(tab==2&&"هفته" in it.first)||(tab==3&&"ماه" in it.first)}
                    OffersPage("بسته انترنت افغانستان",listOf("همه","روزانه","هفتگی","ماهانه","شبانه"),tab,{tab=it},
                        prices.map{ReferenceOffer(it.first,R.drawable.af_roshan_round,it.second,it.third,"افغانی",{go(2049)})},back,home)
                }
                2050,2064->CustomerHome("کاربر نمونوی","عمده فروش","سطح ۱",{Art(R.drawable.jahan_orbit,40)},{go(2057)},
                    "تومان","۰",true,listOf("کیف پول" to {go(2065)},"برداشت" to {go(2062)},"فیش" to null),
                    stories.mapIndexed{i,story->HomeStory(story.first,if(parent==2050)reportHomeStories[i] else story.second,null)},homeTiles.map{it.copy(action={go(2044)})},{go(2053)},
                    if(parent==2050)({go(2051)})else null,if(parent==2050)({go(2052)})else null)
                2054->HistoryPage(ArianaAppUiState(),back,home)
                2055->AccountMenu(back,home,{i->when(i){0->({go(2057)});1->({go(2056)});else->null}})
                2056->LevelFixture(back,home)
                2057->IdentityPage("demo.viewer","کاربر آزمایشی",back,home)
                2058,2059->ChargeFixture(back,home)
                2060->AccountingFixture(back,home){go(2061)}
                2062->WithdrawFixture(back,home){go(2063)}
                2065->WalletOverview("تومان","۰",true,{go(2058)},{go(2066)},null,null,back,home){
                    BlankResult(R.drawable.af_empty_wallet,208,170)
                }
                2066->ExchangeFixture(back,home)
            }
            val active=when(parent){2050,2064->0;2053->1;2054->2;2055->3;else->null}
            if(active!=null)CustomerRail(active,{go(listOf(2064,2053,2054,2055)[it])},Modifier.align(Alignment.BottomCenter))
        }
        when(page){
            2047->TypeDialog({go(parent)}){go(2048)}
            2049->LoginPrompt({go(parent)}){go(2041)}
            2051->ReportDialog{go(parent)}
            2052->PinDialog{go(parent)}
            2061->NewAccountDialog{go(parent)}
            2063->ReferenceOverlay({go(parent)}){
                var q by remember{mutableStateOf("")}
                Column(Modifier.fillMaxWidth().height(536.ru)){
                    Entry(q,{q=it},"جستجوی مشتری",height=56)
                    BlankResult(R.drawable.af_empty_customers,172,141,top=98,gap=49)
                }
            }
        }
    }
}

@Composable
private fun RegisterFixture(back:()->Unit){
    val fields=remember{mutableStateListOf("","","demo@example.test","","","","","")}
    Column{
        ReferenceTop("ثبت نام",back,null)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.ru)){
            listOf("نام و نام خانوادگی","شماره تماس","ایمیل","نام کاربری","کد معرف","پین کد","رمز عبور را وارد کنید","رمز عبور را تکرار کنید").forEachIndexed{i,label->
                if(i==7){
                    Label("رمز عبور شامل :",size=14);Label("× حداقل ۸ کاراکتر",size=12,color=MutedInk)
                    Spacer(Modifier.height(49.ru))
                }
                Entry(fields[i],{fields[i]=it},label,readOnly=i==2,floating=i==2,secret=i>=6)
                Spacer(Modifier.height(if(i==7)40.ru else 16.ru))
            }
            Action("ثبت نام",null,Modifier.fillMaxWidth(),icon=R.drawable.af_submit_check)
        }
    }
}

@Composable
private fun ReportDialog(back:()->Unit){
    ReferenceOverlay(back){
        Row(verticalAlignment=Alignment.CenterVertically){Label("گزارش های فروش",Modifier.weight(1f),14);Action("×",back,fill=Color.White,ink=Ink,height=28)}
        listOf("فروش کل","فروش امروز","بدهی","مفاد","کمیسیون").forEachIndexed{i,name->
            Spacer(Modifier.height(16.ru))
            Row(Modifier.fillMaxWidth().height(64.ru).background(Mist,RoundedCornerShape(16.ru)).padding(16.ru),verticalAlignment=Alignment.CenterVertically){
                Art(listOf(R.drawable.af_report_0,R.drawable.af_report_1,R.drawable.af_report_2,R.drawable.af_report_3,R.drawable.af_report_4)[i],22)
                Spacer(Modifier.width(8.ru));Label(name,Modifier.weight(1f));Column{Label("۰ ریال",size=14,color=if(i==2)Color.Red else Ink);if(i>=3)Label("امروز : ریال",size=11)}
            }
        }
    }
}
@Composable
private fun PinDialog(back:()->Unit){
    var pin by remember{mutableStateOf("")}
    ReferenceOverlay(back){
        Spacer(Modifier.height(24.ru))
        Box(Modifier.fillMaxWidth().padding(horizontal=8.ru)){
            Entry(pin,{pin=it.filter(Char::isDigit).take(4)},"پین کد خود را وارد کنید",floating=true,secret=true,height=59)
            if(pin.isEmpty())Label("- - - -",Modifier.align(Alignment.Center),14,MutedInk)
        }
        Spacer(Modifier.height(20.ru));Row(horizontalArrangement=Arrangement.spacedBy(16.ru)){
            Action("تایید",null,Modifier.weight(1f));Action("انصراف",back,Modifier.weight(1f),Color.White,ActionBlue,outline=ActionBlue)
        }
    }
}

