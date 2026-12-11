package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.example.R

@Composable
internal fun LevelFixture(back:()->Unit,home:()->Unit){
    val names=listOf("سطح برنزی","سطح نقره‌ای","سطح طلایی")
    val copy=listOf("سطح برنزی چیست؟\nسطح برنزی اولین مرحله عضویت در اپلیکیشن است. شما می‌توانید با شماره تماس یا پس از تایید ایمیل وارد شوید و از خدمات اصلی استفاده کنید.\nسقف تراکنش روزانه در این سطح ۲ میلیون تومان می‌باشد. برای افزایش سقف، امکان ارتقا به سطوح بالاتر فراهم است.",
        "سطح نقره‌ای چیست؟\nسطح نقره‌ای مرحله دوم عضویت است. در این مرحله، با ثبت و آپلود تصویر مدرک هویتی مطابق نمونه و ارسال عکس سلفی همراه با مدرک هویت، حساب شما تأیید می‌شود.\nپس از تأیید، می‌توانید تا سقف ۵۰ میلیون تومان در اپلیکیشن خرید انجام دهید و از امکانات بیشتر بهره‌مند شوید.",
        "رهنمای ویدیوی احراز هویت – افغان تلکام (سطح طلایی)\nکاربر گرامی، ویدیو را واضح، بدون قطع‌شدن و با نور کافی ثبت کنید. ابتدا نوع مدرک هویتی خود را بگویید (پاسپورت، تذکره، کارت ملی یا کدام مدرک معتبر). بعد مدرک را واضح مقابل کمره نشان دهید. در آخر، چهره خود را مکمل نشان داده و بگویید:\n«اینجانب (نام و تخلص) این ویدیو را به‌خاطر احراز هویت در اپلیکیشن افغان تلکام ثبت و ارسال می‌کنم.» بعد از تأیید، حساب شما به سطح طلایی ارتقا شده و به تمام امکانات و بلندترین سقف خدمات دسترسی خواهید داشت\nبا تشکر از اعتماد شما🌷")
    Column{ReferenceTop("دسترسی",back,home)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start=24.ru,end=24.ru,top=40.ru)){
            names.forEachIndexed{i,name->
                if(i>0)Box(Modifier.fillMaxWidth().height(72.ru),contentAlignment=Alignment.Center){Art(if(i==1)R.drawable.af_level_arrow_0 else R.drawable.af_level_arrow_1,32,40)}
                Column(Modifier.fillMaxWidth().heightIn(min=if(i==2)244.ru else 184.ru).shadow(3.ru,RoundedCornerShape(20.ru)).border(2.ru,Color(0xFFE6E8EB),RoundedCornerShape(20.ru))
                    .background(if(i==2)Color(0xFFF2F3F5) else Mist,RoundedCornerShape(20.ru)).padding(14.ru)){
                    Row(Modifier.height(38.ru),verticalAlignment=Alignment.CenterVertically){Art(listOf(R.drawable.af_level_0,R.drawable.af_level_1,R.drawable.af_level_2)[i],38)
                        Label(name,Modifier.weight(1f).padding(start=8.ru),18,Ink,FontWeight.Bold)
                        if(i!=1)Action(if(i==0)"سطح فعلی شما" else "ارتقای سطح",null,Modifier.width(128.ru),fill=if(i==0)ActionBlue else Color(0xFFCED1D7),height=32,radius=20,fontSize=14)
                    };Spacer(Modifier.height(14.ru));Label(copy[i],size=13,color=if(i==2)MutedInk else Ink)
                }
            }
        }
    }
}

@Composable
internal fun ChargeFixture(back:()->Unit,home:()->Unit){
    var sum by remember{mutableStateOf("")}
    Box(Modifier.fillMaxSize()){
        Column{ReferenceTop("شارژ موجودی کیف پول",back,home)
            Column(Modifier.padding(horizontal=16.ru,vertical=24.ru)){
                BalancePanel("تومان","۰",true,Modifier.height(118.ru))
                Spacer(Modifier.height(24.ru))
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.ru)){
                    Action("+",{sum=((sum.toLongOrNull()?:0)+1000).toString()},Modifier.width(56.ru),Mist,Color(0xFF009F75),height=56)
                    Box(Modifier.weight(1f)){Entry(sum,{sum=it},"مقدار (تومان)",height=58)}
                    Action("−",{sum=((sum.toLongOrNull()?:0)-1000).coerceAtLeast(0).toString()},Modifier.width(56.ru),Mist,Color.Red,height=56)
                }
                Spacer(Modifier.height(24.ru))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){
                    listOf(10000000,5000000,1000000).forEachIndexed{i,v->
                        if(i>0)Spacer(Modifier.width(16.ru))
                        Action("%,d تومان".format(java.util.Locale.US,v),{sum=v.toString()},Modifier.width(listOf(127,123,120)[i].ru),Mist,MutedInk,height=48,fontSize=14)
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start=29.ru,end=29.ru,bottom=80.ru)){
            listOf("حداکثر شارژ روزانه برای کاربر برنزی","باقیمانده شارژ امروز").forEach{label->
                Row(Modifier.fillMaxWidth().height(40.ru)){Label(label,Modifier.weight(1f));Label("۷,۰۰۰,۰۰۰ تومان",size=14)}
            }
            Action("افزایش موجودی از طریق درگاه آریال",null,Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.ru));Action("افزایش موجودی از طریق واتساپ معرف",null,Modifier.fillMaxWidth(),Color.White,ActionBlue,outline=ActionBlue)
        }
    }
}

@Composable
internal fun AccountingFixture(back:()->Unit,home:()->Unit,add:()->Unit){
    var q by remember{mutableStateOf("")}
    Box(Modifier.fillMaxSize()){
        Column{ReferenceTop("حسابداری",back,home)
            Column(Modifier.padding(24.ru)){
                Box(Modifier.fillMaxWidth().height(60.ru).clip(CircleShape),contentAlignment=Alignment.Center){BalanceTexture(Modifier.matchParentSize());Label("مانده حساب کل :",color=Color.White,weight=FontWeight.Bold)};Spacer(Modifier.height(16.ru))
                Entry(q,{q=it},"جستجو...",height=56);Spacer(Modifier.height(16.ru))
                Row(horizontalArrangement=Arrangement.spacedBy(16.ru)){
                    Action("بستانکار",null,Modifier.weight(1f),Mist,Ink,24)
                    Action("صورت حساب آنلاین",null,Modifier.weight(1f),radius=24)
                }
                BlankResult(R.drawable.af_empty_accounts,208,170)
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(74.ru).background(Mist),contentAlignment=Alignment.Center){
            Action("＋  حساب جدید",add,Modifier.width(290.ru))
        }
    }
}

@Composable
internal fun NewAccountDialog(back:()->Unit){
    var name by remember{mutableStateOf("")};var number by remember{mutableStateOf("")}
    ReferenceOverlay(back){
        Label("ساخت حساب جدید",Modifier.fillMaxWidth(),20,Ink,FontWeight.Bold,TextAlign.Center)
        Spacer(Modifier.height(30.ru));Action("انتخاب مشتری",null,Modifier.fillMaxWidth(),Color.White,Ink,24,42,Color(0xFFECECEC))
        Spacer(Modifier.height(24.ru))
        val focus=remember{FocusRequester()}
        Entry(name,{name=it},"نام و نام خانوادگی",Modifier.focusRequester(focus),floating=true)
        LaunchedEffect(Unit){focus.requestFocus()}
        Spacer(Modifier.height(16.ru));Entry(number,{number=it},"شماره تماس مشتری")
        Spacer(Modifier.height(16.ru));Action("ساخت حساب جدید",null,Modifier.align(Alignment.CenterHorizontally).width(162.ru))
    }
}

@Composable
internal fun WithdrawFixture(back:()->Unit,home:()->Unit,customer:()->Unit){
    val values=remember{mutableStateListOf("","","","")}
    Box(Modifier.fillMaxSize()){
        Column{ReferenceTop("افزودن برداشت",back,home)
            Column(Modifier.padding(24.ru)){
                Label("انتخاب واحد پولی",size=14);Spacer(Modifier.height(11.ru))
                Row(Modifier.fillMaxWidth().height(50.ru).background(Mist,RoundedCornerShape(20.ru)).padding(horizontal=10.ru),verticalAlignment=Alignment.CenterVertically){
                    Label("تومان",Modifier.weight(1f));Art(R.drawable.af_toman,22,16);Label(" ﹀",size=13)
                }
                Row(Modifier.height(60.ru),verticalAlignment=Alignment.CenterVertically){Label("موجودی کیف پول تومان :",Modifier.weight(1f),14);Label("۰ تومان",size=13)}
                listOf("مقدار ( تومان )","شماره کارت مقصد","نام گیرنده","توضیحات").forEachIndexed{i,label->
                    Box{Entry(values[i],{values[i]=it},label,height=if(i==3)102 else 54)
                        if(i==2)Box(Modifier.align(Alignment.CenterEnd).size(54.ru).clickable(onClick=customer),contentAlignment=Alignment.Center){Art(R.drawable.af_recipient,24,description="جستجوی مشتری")}
                    };Spacer(Modifier.height(20.ru))
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(74.ru).background(Mist).padding(16.ru)){Action("ثبت",null,Modifier.fillMaxWidth(),icon=R.drawable.af_submit_check)}
    }
}

@Composable
private fun CurrencyHeading(title:String,eye:(()->Unit)?=null){
    Box(Modifier.fillMaxWidth().height(24.ru),contentAlignment=Alignment.Center){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.ru)){repeat(106){Spacer(Modifier.weight(1f).height(1.ru).background(Color(0xFFB2BFEA)))}}
        Label(title,Modifier.background(Mist).padding(horizontal=8.ru),16,Ink,FontWeight.Bold)
        if(eye!=null)Box(Modifier.align(Alignment.CenterEnd).clickable(onClick=eye)){Art(R.drawable.af_eye,24)}
    }
}

@Composable
internal fun ExchangeFixture(back:()->Unit,home:()->Unit){
    val names=listOf("تومان","دلار","لیر","افغانی")
    val flags=listOf(R.drawable.af_toman,R.drawable.af_usd,R.drawable.af_try,R.drawable.af_afn)
    var source by remember{mutableIntStateOf(1)};var dest by remember{mutableIntStateOf(2)}
    var shown by remember{mutableStateOf(true)};var amount by remember{mutableStateOf("۰")}
    val blue=Color(0xFFE5E9F8);val line=Color(0xFFE5E7EB)
    Column{ReferenceTop("تبدیل موجودی",back,home)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start=24.ru,end=24.ru,top=28.ru)){
            CurrencyHeading("ارز مبدا"){shown=!shown};Spacer(Modifier.height(17.ru))
            names.forEachIndexed{i,n->
                val shape=RoundedCornerShape(10.ru)
                Row(Modifier.fillMaxWidth().height(58.ru).clip(shape).background(if(i==source)blue else Color.White)
                    .border(1.ru,if(i==source)ActionBlue else line,shape).clickable{if(dest==i)dest=source;source=i}.padding(12.ru),
                    verticalAlignment=Alignment.CenterVertically){
                    Art(flags[i],24,18);Spacer(Modifier.width(8.ru));Label("موجودی "+n+" :",Modifier.weight(1f),14);Label((if(shown)"۰ " else "•• ")+n,size=13)
                };Spacer(Modifier.height(12.ru))
            }
            Spacer(Modifier.height(20.ru));CurrencyHeading("ارز مقصد");Spacer(Modifier.height(17.ru))
            Row(horizontalArrangement=Arrangement.spacedBy(12.ru)){
                listOf(0,3,2,1).filter{it!=source}.forEach{i->Action(names[i],{dest=i},Modifier.weight(1f),if(i==dest)blue else Color.White,Ink,9,38,if(i==dest)ActionBlue else line,flags[i])}
            }
            Spacer(Modifier.height(32.ru));CurrencyHeading("مقدار");Spacer(Modifier.height(9.ru))
            Box{Entry(amount,{amount=it},"مقدار",ltr=true);Row(Modifier.align(Alignment.TopEnd).offset(x=12.ru,y=(-12).ru)){Label(names[source],size=13,color=MutedInk);Art(flags[source],20,16)}}
        }
    }
}

