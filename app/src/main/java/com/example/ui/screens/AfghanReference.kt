package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import com.example.R

internal val Ink = com.example.ui.theme.ArianaColors.TextPrimary
internal val ActionBlue = com.example.ui.theme.ArianaColors.PrimaryBlue
internal val Mist = com.example.ui.theme.ArianaColors.SurfaceMuted
internal val MutedInk = com.example.ui.theme.ArianaColors.TextSecondary
internal val CarrierFont = com.example.ui.theme.JahanFontFamily
private val ReferenceScale = compositionLocalOf { 1f }
internal val Int.ru: Dp @Composable get() = (this * ReferenceScale.current).dp
internal val Int.typeSize: TextUnit @Composable get() = (this * ReferenceScale.current * 1.06f).coerceIn(15f, 32f).sp

@Composable
internal fun ReferenceFrame(modifier: Modifier = Modifier, surface: Color = Color.White, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize().background(surface)) {
        CompositionLocalProvider(ReferenceScale provides maxWidth.value / 580f, LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(Modifier.fillMaxSize(),content=content)
        }
    }
}

@Composable
internal fun Label(value: String, modifier: Modifier = Modifier, size: Int = 16, color: Color = Ink,
                   weight: FontWeight = FontWeight.Normal, align: TextAlign = TextAlign.Start) {
    Text(com.example.ui.components.latinDigitText(value),modifier,style=TextStyle(fontFamily=CarrierFont,fontSize=size.typeSize,lineHeight=(size*1.5f*ReferenceScale.current*1.06f).coerceIn(23f, 46f).sp,
        color=color,fontWeight=weight,textAlign=align,textDirection=TextDirection.ContentOrRtl))
}

@Composable
internal fun Art(id: Int, width: Int, height: Int = width, description: String? = null, modifier: Modifier = Modifier) {
    Image(painterResource(id),description,modifier.size(width.ru,height.ru),contentScale=ContentScale.Fit)
}

internal val LocalCustomerHome = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun ReferenceTop(title: String, back: (() -> Unit)? = null, home: (() -> Unit)? = LocalCustomerHome.current) {
    com.example.ui.components.JahanHeader(title, start = {
        if(back!=null) androidx.compose.material3.IconButton(onClick=back,modifier=Modifier.testTag("back_button")) {
            Art(R.drawable.af_back,28,description="بازگشت")
        }
    }, end = {
        if(home!=null) androidx.compose.material3.IconButton(onClick=home){Art(R.drawable.af_home,28,description="خانه")}
    })
}

@Composable
internal fun Action(label: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier,
                    fill: Color = ActionBlue, ink: Color = Color.White, radius: Int = 8, height: Int = 42,
                    outline: Color? = null, icon: Int? = null, fontSize:Int=16) {
    val shape=if(radius == 8) JahanStyle.ControlShape else RoundedCornerShape(radius.ru)
    val edge=if(outline!=null) Modifier.border(1.ru,outline,shape) else Modifier
    Row(modifier.heightIn(min=height.ru.coerceAtLeast(48.dp)).clip(shape).then(if(fill == ActionBlue) Modifier.skySurface() else Modifier.background(fill)).then(edge)
        .clickable(enabled=onClick!=null,role=Role.Button){onClick?.invoke()}.padding(horizontal=8.ru),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
        if(icon!=null && icon !in listOf(R.drawable.af_google,R.drawable.af_search)){Art(icon,20);Spacer(Modifier.width(7.ru))}
        Label(label,size=fontSize,color=ink,weight=FontWeight.Medium,align=TextAlign.Center)
        if(icon!=null && icon in listOf(R.drawable.af_google,R.drawable.af_search)){Spacer(Modifier.width(7.ru));Art(icon,20)}
    }
}

@Composable
internal fun Entry(value: String, change: (String)->Unit, hint: String, modifier: Modifier = Modifier,
                   floating: Boolean = false, ltr: Boolean = false, secret: Boolean = false,
                   readOnly: Boolean = false, height: Int = 54, keyboard: KeyboardType = KeyboardType.Text) {
    var visible by rememberSaveable { mutableStateOf(false) }
    val shape=JahanStyle.ControlShape
    Box(modifier.fillMaxWidth().heightIn(min=height.ru.coerceAtLeast(56.dp))) {
        val edge=Modifier.border(1.dp, com.example.ui.theme.ArianaColors.Border, shape)
        Box(Modifier.fillMaxWidth().heightIn(min=height.ru.coerceAtLeast(56.dp)).clip(shape).background(if(readOnly) Mist else com.example.ui.theme.ArianaColors.SurfaceSubtle).then(edge)
            .padding(horizontal=18.ru, vertical=12.dp),contentAlignment=if(ltr) Alignment.CenterEnd else Alignment.CenterStart) {
            BasicTextField(value,change,Modifier.fillMaxWidth().then(if(secret)Modifier.padding(end=48.dp) else Modifier)
                .semantics { contentDescription=hint },readOnly=readOnly,singleLine=height<=60,
                textStyle=TextStyle(fontFamily=CarrierFont,fontSize=16.typeSize,color=Ink,textDirection=if(ltr)TextDirection.Ltr else TextDirection.ContentOrRtl,textAlign=if(ltr)TextAlign.Left else TextAlign.Right),
                keyboardOptions=KeyboardOptions(keyboardType=if(secret)KeyboardType.Password else keyboard),
                visualTransformation=if(secret && !visible)PasswordVisualTransformation() else VisualTransformation.None,
                cursorBrush=SolidColor(ActionBlue),decorationBox={ input ->
                    Box(Modifier.fillMaxWidth(),contentAlignment=if(ltr)Alignment.CenterEnd else Alignment.CenterStart) { if(value.isEmpty()&&!floating)Label(hint,Modifier.fillMaxWidth(),color=MutedInk);input() }
                })
            if(secret)Box(Modifier.align(Alignment.CenterEnd).clickable(role=Role.Button){visible=!visible}.semantics{contentDescription=if(visible)"پنهان کردن" else "نمایش"}.size(48.dp),contentAlignment=Alignment.Center){Art(R.drawable.af_eye,18)}
        }
        if(floating)Label(hint,Modifier.align(Alignment.TopStart).offset(x=12.ru,y=(-12).ru).background(Color.White).padding(horizontal=6.ru),13)
    }
}

internal val railLabels=listOf("صفحه اصلی","دسته بندی ها","تاریخچه","منو کاربر")
internal val railIdleIcons=listOf(R.drawable.af_nav_idle_home,R.drawable.af_nav_idle_categories,R.drawable.af_nav_idle_history,R.drawable.af_nav_idle_menu)
internal val railIcons=listOf(R.drawable.af_nav_home,R.drawable.af_nav_categories,R.drawable.af_nav_history,R.drawable.af_nav_menu)
@Composable
internal fun CustomerRail(active:Int,onSelect:(Int)->Unit, modifier:Modifier=Modifier) {
    Row(modifier.fillMaxWidth().padding(start=16.ru,end=16.ru,bottom=18.ru).height(64.ru)
        .clip(CircleShape).background(Color(0xCC002CBB)).padding(8.ru),horizontalArrangement=Arrangement.spacedBy(16.ru)) {
        railLabels.forEachIndexed { index,name ->
            val selected=active==index
            val size=if(selected)Modifier.weight(1f) else Modifier.width(48.ru)
            Box(size.fillMaxHeight().clip(CircleShape).background(if(selected)Color.White else Color.White.copy(alpha=.10f))
                .clickable(role=Role.Tab){onSelect(index)}.semantics { this.selected=selected;contentDescription=name }) {
                if(selected)Label(name,Modifier.align(Alignment.Center),14,ActionBlue)
                Box(Modifier.align(if(selected)Alignment.CenterStart else Alignment.Center).padding(start=if(selected)4.ru else 0.dp)
                    .size(if(selected)40.ru else 48.ru).clip(CircleShape).background(if(selected)ActionBlue else Color.Transparent),contentAlignment=Alignment.Center) {
                    Art((if(selected)railIcons else railIdleIcons)[index],24)
                }
            }
        }
    }
}

@Composable
internal fun WelcomePage(login:()->Unit,register:()->Unit,guest:()->Unit,logo:Int,brand:String,google:(()->Unit)?=null,support:(()->Unit)?=null) {
    Column(
        Modifier.fillMaxSize().background(com.example.ui.theme.ArianaColors.Background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(painterResource(logo), brand, Modifier.size(90.dp), contentScale = ContentScale.Fit)
        Spacer(Modifier.height(20.dp))
        Text("به $brand خوش آمدید", style = com.example.ui.theme.ArianaTypography.ScreenTitle, color = CustomerInk)
        Spacer(Modifier.height(8.dp))
        Text("بسته‌های انترنت، شارژ موبایل و خدمات بازی", style = com.example.ui.theme.ArianaTypography.Secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(36.dp))
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            com.example.ui.components.PrimaryButton("ورود", login)
            com.example.ui.components.SecondaryButton("ثبت نام با موبایل", register)
            google?.let { com.example.ui.components.SecondaryButton("ادامه با گوگل", it) }
            androidx.compose.material3.TextButton(onClick = guest, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Outlined.Storefront, null, tint = CustomerBlue)
                Spacer(Modifier.width(8.dp))
                Text("ورود میهمان", color = CustomerBlue)
            }
            Text("برای دیدن خدمات و قیمت‌ها نیازی به حساب نیست.", style = com.example.ui.theme.ArianaTypography.Caption,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            SupportWhatsAppButton("login_whatsapp")
            support?.let { androidx.compose.material3.TextButton(onClick = it, modifier = Modifier.fillMaxWidth()) { Text("ارتباط با پشتیبانی") } }
        }
    }
}

@Composable
internal fun LiveRail(selected:Int, onSelect:(Int)->Unit) {
    CustomerTabs(selected,onSelect)
}
