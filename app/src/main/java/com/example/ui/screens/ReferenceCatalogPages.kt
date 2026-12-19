package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.res.painterResource
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*

internal data class CatalogTile(val title:String, val artwork:Int?, val imageUrl:String?=null, val action:(()->Unit)?=null)
@Composable internal fun CatalogTileImage(tile:CatalogTile,size:Int) {
    if(tile.imageUrl != null) coil.compose.AsyncImage(tile.imageUrl,tile.title,Modifier.size(size.ru),contentScale=androidx.compose.ui.layout.ContentScale.Fit)
    else tile.artwork?.let{Art(it,size)}
}
internal data class CatalogGroup(val title:String,val tiles:List<CatalogTile>)

@Composable
internal fun StorePaging(window: BusinessWindow<*>) {
    if (window.page > 0 || window.next != null || window.error != null || window.loading)
        BusinessPageControls(window)
}

@Composable
internal fun CategoryPage(
    groups: List<CatalogGroup>, loading: Boolean, back: () -> Unit, home: (() -> Unit)?,
    international: (() -> Unit)?, scroll: ScrollState = rememberScrollState(), bottomSpace: Int = 24,
    refresh: (() -> Unit)? = null, search: (() -> Unit)? = null,
    before: @Composable () -> Unit = {}, after: @Composable () -> Unit = {}
) {
    Column(Modifier.fillMaxSize().background(ArianaColors.Background)) {
        CustomerHeader("همهٔ خدمات", back) {
            if (search != null) IconButton(onClick = search) { Icon(Icons.Outlined.Search, "جستجوی بسته‌ها", tint = CustomerInk) }
            if (refresh != null) IconButton(onClick = refresh, enabled = !loading) { Icon(Icons.Outlined.Refresh, "تازه‌سازی خدمات", tint = CustomerBlue) }
            if (home != null) IconButton(onClick = home) { Icon(Icons.Outlined.Home, "خانه") }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = bottomSpace.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            before()
            if (international != null) CustomerGroup {
                CustomerRowLink("بسته‌های بین‌المللی", Icons.Outlined.Public, onClick = international)
            }
            if (loading && groups.isEmpty()) LoadingState()
            groups.forEach { group ->
                Text(group.title, style = ArianaTypography.SectionHeading, color = CustomerInk)
                StoreTiles(group.tiles)
            }
            after()
        }
    }
}

internal data class CarrierOption(val name:String,val artwork:Int?,val selected:Boolean,val action:()->Unit, val alreadyMuted:Boolean=false,val logoUrl:String?=null)

@Composable
internal fun OperatorPage(
    operators: List<CarrierOption>, phone: String, change: (String) -> Unit, back: () -> Unit,
    home: (() -> Unit)?, show: (() -> Unit)?, airtime: (() -> Unit)? = null,
    heading:String="بسته‌های انترنت", country:String="افغانستان", prefix:String="+93", direct: Boolean = false,
    controls: @Composable () -> Unit = {}
) {
    if (direct) {
        Page(heading, back) {
            CustomerLabel("شبکهٔ موبایل در " + country, Modifier.padding(bottom = 10.dp), bold = true)
            operators.forEach { op ->
                Row(Modifier.padding(bottom = 9.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .border(1.dp,Color(0xffe5e7ea),RoundedCornerShape(10.dp)).clickable(onClick = op.action)
                    .padding(12.dp), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                    NetworkArt(op.artwork, op.logoUrl)
                    CustomerLabel(op.name, Modifier.weight(1f))
                    CustomerLabel("‹",color = Color(0xff1495eb))
                }
            }
            controls()
            if (airtime != null) TextButton(onClick = airtime) { CustomerLabel("شارژ سیم‌کارت", color = LinkBlue) }
        }
        return
    }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background)) {
        CustomerHeader(heading, back) {
            if (home != null) IconButton(onClick = home) { Icon(Icons.Outlined.Home, "خانه") }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("شبکهٔ موبایل در $country", style = ArianaTypography.SectionHeading, color = CustomerInk)
            if (operators.isNotEmpty()) CustomerGroup {
                Column(Modifier.selectableGroup()) {
                    operators.forEachIndexed { i, op ->
                        if (i > 0) HorizontalDivider(color = ArianaColors.Divider)
                        Row(Modifier.fillMaxWidth().selectable(op.selected, role = Role.RadioButton, onClick = op.action)
                            .heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if(op.logoUrl!=null) coil.compose.AsyncImage(op.logoUrl,op.name,Modifier.size(46.dp),contentScale=androidx.compose.ui.layout.ContentScale.Fit)
                            else if (op.artwork != null) Image(painterResource(op.artwork), null, Modifier.size(42.dp, 36.dp))
                            else Icon(Icons.Outlined.SignalCellularAlt, null, tint = CustomerBlue)
                            Text(op.name, Modifier.weight(1f), style = ArianaTypography.BodyMedium, color = CustomerInk)
                            RadioButton(op.selected, null)
                        }
                    }
                }
            }
            controls()
            AppTextField(phone, change, "شمارهٔ دریافت‌کننده (اختیاری)", prefix, keyboardType = KeyboardType.Phone, testTag = "internet_phone")
            PrimaryButton("مشاهده محصولات", onClick = { show?.invoke() }, enabled = show != null, testTag = "internet_show_packages")
            if (airtime != null) SecondaryButton("شارژ سیم‌کارت", airtime)
        }
    }
}

internal data class ReferenceOffer(val title:String,val artwork:Int?,val buy:String?,val sale:String?,val currency:String,val select:(()->Unit)?, val description:String="", val imageUrl:String?=null, val unavailable:String="فعلاً قابل خرید نیست")

@Composable
internal fun StoreFilters(labels: List<String>, selected: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            val chosen = i == selected
            Box(Modifier.heightIn(min=48.dp).clip(RoundedCornerShape(16.dp))
                .selectable(chosen, role = Role.Tab, onClick = { select(i) }), contentAlignment = Alignment.Center) {
                Text(label, Modifier.background(if (chosen) CustomerBlue else Color.White, CircleShape)
                    .border(1.dp, if (chosen) CustomerBlue else ArianaColors.Border, CircleShape)
                    .padding(vertical = 8.dp, horizontal = 13.dp),
                    style = ArianaTypography.BodyMedium, fontSize = 14.sp, color = if (chosen) Color.White else CustomerInk)
            }
        }
    }
}

@Composable
internal fun OffersPage(
    title: String, tabs: List<String>, selected: Int, pick: (Int) -> Unit, offers: List<ReferenceOffer>,
    back: () -> Unit, home: (() -> Unit)?, loading: Boolean = false, failed: Boolean = false,
    filters: @Composable () -> Unit = {},
    controls: @Composable () -> Unit = {}
) {
    Column(Modifier.fillMaxSize().background(ArianaColors.Background)) {
        CustomerHeader(title, back) {
            if (home != null) IconButton(onClick = home) { Icon(Icons.Outlined.Home, "خانه") }
        }
        filters()
        if (tabs.isNotEmpty()) Box(Modifier.padding(horizontal = 16.dp)) { StoreFilters(tabs, selected, pick) }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (offers.isEmpty() && !loading && !failed) item {
                CustomerEmpty("بسته‌ای یافت نشد", "شبکه یا فیلتر دیگری را انتخاب کنید.", Icons.Outlined.Inventory2)
            }
            items(offers.size) { index ->
                val offer = offers[index]
                CustomerGroup {
                    Column(Modifier.fillMaxWidth().clickable(enabled = offer.select != null, role = Role.Button) { offer.select?.invoke() }
                        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val painter = offer.artwork?.let { painterResource(it) }
                            if (offer.imageUrl != null) coil.compose.AsyncImage(offer.imageUrl, null, Modifier.size(42.dp), error = painter, placeholder = painter)
                            else if (painter != null) Image(painter, null, Modifier.size(42.dp))
                            Text(latinDigitText(offer.title), Modifier.weight(1f), style = ArianaTypography.CardTitle, color = CustomerInk)
                        }
                        if (offer.description.isNotBlank()) Text(offer.description, style = ArianaTypography.Secondary)
                        if (offer.buy != null) {
                            Text("قیمت خرید  " + offer.buy + " " + offer.currency, style = ArianaTypography.Secondary)
                            Text("قیمت فروش", style = ArianaTypography.Secondary)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val price = offer.sale?.takeIf { it.isNotBlank() && it != "—" }
                            Text(if (price == null) "قیمت تعیین نشده" else price + " " + offer.currency,
                                Modifier.weight(1f), style = ArianaTypography.BodyMedium, color = CustomerBlue)
                            if (offer.select != null) {
                                Text("انتخاب", style = ArianaTypography.BodyMedium, color = CustomerBlue)
                                Icon(Icons.Outlined.ChevronLeft, null, tint = CustomerBlue)
                            } else if (price != null) Text(offer.unavailable, Modifier.weight(1f), style = ArianaTypography.Caption)
                        }
                    }
                }
            }
            item { controls() }
        }
    }
}

@Composable internal fun NetworkArt(art: Int?, url: String?, modifier: Modifier = Modifier.size(43.dp)) {
    val fallback = painterResource(art ?: com.example.R.drawable.jn_recharge)
    if (url == null) Image(fallback, null, modifier)
    else coil.compose.AsyncImage(url, null, modifier, placeholder = fallback, error = fallback)
}

@Composable internal fun PlanCard(offer: ReferenceOffer) {
    Column(Modifier.padding(bottom = 9.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
        .border(1.dp,Color(0xffe5e7ea),RoundedCornerShape(10.dp))
        .clickable(enabled = offer.select != null, role = Role.Button) { offer.select?.invoke() }.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start) {
            NetworkArt(offer.artwork, offer.imageUrl)
            Column {
                CustomerLabel(offer.title,bold = true)
                if (offer.description.isNotBlank()) CustomerLabel(offer.description, size = 12, color = Color(0xff6e7d89))
            }
        }
        HorizontalDivider(Modifier.padding(top = 8.dp, bottom = 10.dp),color = Color(0xffeef2f4))
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
            CustomerLabel("قیمت بسته")
            CustomerLabel(offer.sale?.takeUnless { it == "—" }?.let { it + " " + offer.currency } ?: "قیمت تعیین نشده",
                bold = true, color = PriceGreen)
        }
        if (offer.select == null) CustomerLabel(offer.unavailable, size = 12)
    }
}
