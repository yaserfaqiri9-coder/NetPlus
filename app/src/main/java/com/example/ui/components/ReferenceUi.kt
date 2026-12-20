package com.example.ui.components

import com.example.ui.theme.JahanStyle

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.domain.model.Currency
import com.example.domain.model.formatCurrencyAmount
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography

val LocalReferenceMenu = staticCompositionLocalOf<() -> Unit> { {} }

/** Icons and artwork are extracted from the approved HTML, not approximated Material icons. */
@Composable
fun ReferenceIcon(name: String, description: String?, modifier: Modifier = Modifier, tint: Color = ArianaColors.TextPrimary) {
    val resource = when (name) {
        "home" -> R.drawable.jn_line_home
        "trans" -> R.drawable.jn_line_trans
        "docs" -> R.drawable.jn_line_docs
        "team" -> R.drawable.jn_line_team
        "menu" -> R.drawable.jn_line_menu
        "report" -> R.drawable.jn_line_report
        "back" -> R.drawable.jn_line_back
        else -> R.drawable.jn_line_bell
    }
    Image(painterResource(resource), description, modifier.size(23.dp), colorFilter = ColorFilter.tint(tint))
}

@Composable
fun ReferencePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = JahanStyle.CardShape, color = Color.White, shadowElevation = JahanStyle.CardElevation,
        border = BorderStroke(1.dp, ArianaColors.Border)) {
        Column(Modifier.padding(12.dp), content = content)
    }
}

@Composable
fun ReferenceWalletHero(balanceMinor: Long, currency: Currency, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().heightIn(min = 142.dp).clip(RoundedCornerShape(18.dp))
        .background(JahanStyle.Sky).padding(18.dp)) {
        Column(Modifier.padding(end = 94.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("موجودی کیف پول", style = ArianaTypography.BodyMedium, color = Color.White)
            Text(formatCurrencyAmount(balanceMinor, currency), style = ArianaTypography.BalanceAmount.copy(fontSize = 27.sp),
                modifier = Modifier.testTag("wallet_hero_balance"))
        }
        Image(painterResource(R.drawable.jn_wallet), null,
            Modifier.align(Alignment.CenterEnd).size(90.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xEBFFFFFF)).padding(4.dp))
    }
}

/** Max-width 344dp dialog, independently scrollable body and fixed actions. Back/outside dismiss. */
@Composable
fun ReferenceDialog(title: String, onDismiss: () -> Unit, modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),shape = JahanStyle.ControlShape) { Text("بستن") }
    }, content: @Composable ColumnScope.() -> Unit) {
    ReferenceModal(title,onDismiss,title.startsWith("جزئیات"),modifier,actions,content)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun Modifier.visibleFormWindow(): Modifier {
    val view = androidx.compose.ui.platform.LocalView.current
    val host = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    DisposableEffect(host) {
        val original=host?.attributes?.softInputMode
        host?.setSoftInputMode(if(android.os.Build.VERSION.SDK_INT>=30)
            android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            else android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { if(original!=null)host.setSoftInputMode(original) }
    }
    var obscured by remember(view) { mutableIntStateOf(0) }
    DisposableEffect(view) {
        val frame = android.graphics.Rect()
        val point = IntArray(2)
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            view.getWindowVisibleDisplayFrame(frame)
            view.getLocationOnScreen(point)
            if (!frame.isEmpty && view.height > 0) {
                val hidden = point[1] + view.height - frame.bottom
                obscured = if (hidden in 1 until view.height) hidden else 0
            }
        }
        val observer = view.viewTreeObserver
        observer.addOnGlobalLayoutListener(listener)
        onDispose { if (observer.isAlive) observer.removeOnGlobalLayoutListener(listener) }
    }
    // IME, navigation buttons and a resized dialog can report overlapping areas.
    return windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets(bottom = obscured)))
}

@Composable
private fun ReferenceModal(title: String,onDismiss: () -> Unit,sheet: Boolean,modifier: Modifier,
    actions: @Composable RowScope.() -> Unit,content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss,properties = DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        var entered by remember { mutableStateOf(false) }
        var drag by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) { entered = true }
        val progress by animateFloatAsState(if(entered) 1f else 0f,
            tween(if(sheet) 220 else 200,easing = androidx.compose.animation.core.CubicBezierEasing(.2f,.8f,.2f,1f)),label = "referenceModalMotion")
        val fade by animateFloatAsState(if(entered) 1f else 0f,tween(160),label = "referenceModalFade")
        val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 360
        Box(Modifier.fillMaxSize().background(Color(0x6B0F1B2D).copy(alpha = .42f * fade))
            .visibleFormWindow()
            .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
            .padding(start = if(sheet) 0.dp else 20.dp,end = if(sheet) 0.dp else 20.dp,top = if(sheet) 12.dp else 16.dp,bottom = if(sheet) 0.dp else 16.dp),
            contentAlignment = if(sheet) Alignment.BottomCenter else Alignment.Center) {
            Surface(modifier.then(if(sheet) Modifier.fillMaxWidth() else Modifier.widthIn(max = 344.dp).fillMaxWidth())
                .then(if (typing && sheet) Modifier.fillMaxHeight() else Modifier.graphicsLayer {
                    translationY = (if(sheet) 28.dp.toPx() else 6.dp.toPx()) * (1f - progress) + drag
                    scaleX = if(sheet) 1f else .98f + .02f * progress; scaleY = scaleX
                    alpha = if(sheet) 1f else .5f + .5f * progress
                }).pointerInput(Unit) { detectTapGestures {} },
                shape = if(sheet) JahanStyle.SheetShape else JahanStyle.DialogShape,
                color = Color.White,border = BorderStroke(1.dp,Color(0xFFE6EDF4)),shadowElevation = 8.dp) {
                Column {
                    if(sheet && !typing && !short) Box(Modifier.fillMaxWidth().height(24.dp).pointerInput(onDismiss) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, amount -> change.consume(); drag = (drag + amount).coerceAtLeast(0f) },
                            onDragEnd = { if(drag > 70.dp.toPx()) onDismiss() else drag = 0f },onDragCancel = { drag = 0f })
                    },contentAlignment = Alignment.Center) { Box(Modifier.size(36.dp,4.dp).background(Color(0xFFD3DCE6),RoundedCornerShape(4.dp))) }
                    if (!typing && !short) Row(Modifier.fillMaxWidth().padding(start = 18.dp,end = 18.dp,top = if(sheet) 2.dp else 17.dp,bottom = 8.dp),verticalAlignment = Alignment.CenterVertically) {
                        Text(title,style = ArianaTypography.ScreenTitle.copy(fontSize = 17.sp,lineHeight = 26.35.sp),modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismiss,modifier = Modifier.size(44.dp),contentPadding = PaddingValues(0.dp),shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.textButtonColors(containerColor = Color(0xFFF4F7FA))) {
                            androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
                                val a = size.width/24f
                                drawLine(Color(0xFF627489),androidx.compose.ui.geometry.Offset(6*a,6*a),androidx.compose.ui.geometry.Offset(18*a,18*a),1.8f*a,cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(Color(0xFF627489),androidx.compose.ui.geometry.Offset(18*a,6*a),androidx.compose.ui.geometry.Offset(6*a,18*a),1.8f*a,cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            }
                        }
                    }
                    Column(Modifier.weight(1f,fill = typing || short).verticalScroll(rememberScrollState()).padding(start = 20.dp,end = 20.dp,top = 2.dp,bottom = 16.dp),content = content)
                    HorizontalDivider(color = Color(0xFFEDF1F5))
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp,end = 12.dp,top = if(typing) 4.dp else 12.dp,bottom = if(typing || short) 10.dp else 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),verticalAlignment = Alignment.CenterVertically,content = actions)
                }
            }
        }
    }
}

/** Input sheets remain above the IME, with a draggable Material sheet and native Back support. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferencePurchaseSheet(title: String,onDismiss: () -> Unit,actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    ReferenceModal(title,onDismiss,true,Modifier,actions,content)
}

@Composable
fun ReferenceServiceGrid(onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val labels = listOf("بسته‌های انترنت", "تماس رایگان", "شبکه‌های اجتماعی", "شارژ موبایل", "سکه‌های بازی", "پابجی موبایل", "تماس بین‌المللی", "ابزارهای آنلاین", "خدمات دیگر", "کارت وای‌فای")
    val art = listOf(R.drawable.jn_internet, R.drawable.jn_voice, R.drawable.jn_social, R.drawable.jn_recharge,
        R.drawable.jn_games, R.drawable.jn_pubg, R.drawable.jn_international, R.drawable.jn_tools, R.drawable.jn_digital, R.drawable.ref_card)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        labels.indices.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { index ->
                    Column(Modifier.weight(1f).heightIn(min = 122.dp).clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(Color.White, Color(0xFFF8FBFF))))
                        .border(1.dp, Color(0xFFE7EDF4), RoundedCornerShape(16.dp))
                        .clickable { onSelect(index) }.testTag("reference_service_$index")
                        .then(Modifier.padding(0.dp)), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        // The final HTML uses column-reverse: artwork above its label.
                        Image(painterResource(art[index]), null,
                            Modifier.size(width = if (index == 5) 43.dp else 67.dp, height = if(index == 5) 43.dp else 64.dp)
                                .then(if (index == 5) Modifier.clip(RoundedCornerShape(12.dp)).border(2.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier), contentScale = ContentScale.Fit)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.heightIn(min = 37.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text(labels[index], style = ArianaTypography.BodyMedium.copy(fontSize = 12.sp, lineHeight = 18.6.sp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

fun referenceProviderArtwork(code: String): Int? = when (code.uppercase()) {
    "AWCC", "AFGHAN WIRELESS" -> R.drawable.jn_operator_awcc
    "ROSHAN" -> R.drawable.jn_operator_roshan
    "ETISALAT" -> R.drawable.jn_operator_etisalat
    "ATOMA", "MTN" -> R.drawable.jn_operator_atoma
    "SALAAM" -> R.drawable.jn_operator_salaam
    else -> null
}
