package com.example.ui.screens

import androidx.compose.foundation.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.*
import com.example.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.ArianaAppUiState
import com.example.domain.model.*
import com.example.ui.components.*
import com.example.data.remote.catalogArtworkUrl

internal fun marketPhone(raw:String,prefix:String,digits:Int):String? {
    val value=AfghanPhoneUtils.toAsciiDigits(raw).replace(Regex("[\\s()-]"),"")
    if(prefix=="+93")return AfghanPhoneUtils.tryNormalizeToE164(value)
    val local=when {
        value.startsWith(prefix)->value.removePrefix(prefix)
        value.startsWith("00"+prefix.drop(1))->value.drop(prefix.length+1)
        value.length==digits->value
        else->value.removePrefix("0")
    }
    return (prefix+local).takeIf{local.length==digits&&local.all{it in '0'..'9'}}
}

internal fun GameService.isCountryPackage() = marketKind in setOf("internet", "voice", "sms")

// Scoped provider IDs have the form prov_jn_country_<dial code>_<network>.
// Legacy networks are domestic unless explicitly linked to an older custom market.
internal fun String.matchesProviderCountry(prefix: String, legacyAllowed: Boolean = prefix == "+93"): Boolean =
    if (startsWith("prov_jn_country_")) startsWith("prov_jn_country_" + prefix.removePrefix("+") + "_")
    else legacyAllowed

internal fun GameService.acceptsNetwork(id: String?): Boolean =
    id == null || id.matchesProviderCountry(if (marketKind.isBlank()) "+93" else dialPrefix,
        marketKind.isBlank() || dialPrefix == "+93" || !this.id.startsWith("svc_jn_market_"))

@Composable internal fun ServiceMarket(state:ArianaAppUiState,kind:String,back:()->Unit,
    buy:(ProductPackage,String)->Unit,favorite:(String)->Unit,legacyId:String?=null,legacy:@Composable (()->Unit)->Unit){
    val markets=rememberCatalogWindow(state,"games",mapOf("market" to kind))
    var selection by rememberSaveable(kind){mutableStateOf("")}
    val domestic=kind=="internet"||kind=="recharge"
    val options=markets.rows.mapNotNull{it.game}.filter{it.isActive&&it.marketKind==kind}.sortedBy{it.homeOrder}
    val selected=options.find{it.id==selection}
    fun reset(){selection=""}
    androidx.activity.compose.BackHandler(selection.isNotEmpty()){reset()}
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    if (selection == "#default") {
        saved.SaveableStateProvider(selection) { legacy(::reset) }
        return
    }
    if (selected == null) {
        Page("انتخاب کشور",back) {
            if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
            val countries = buildList {
                if (domestic || legacyId!=null && options.none{it.dialPrefix=="+93"}) add(Triple("#default","افغانستان","+93"))
                options.forEach { add(Triple(it.id, it.countryName.ifBlank { it.name }, it.dialPrefix)) }
            }.distinctBy { it.second.trim() to it.third }
            Paper {
                CustomerLabel("رزرو برای", Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp), bold = true)
                countries.chunked(2).forEachIndexed { index, pair ->
                    if (index > 0) Spacer(Modifier.height(7.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        pair.forEach { (id, name, prefix) ->
                            val flag = when (prefix) {
                                "+93" -> R.drawable.ref_flag0
                                "+98" -> R.drawable.ref_flag1
                                "+90" -> R.drawable.ref_flag2
                                "+964" -> R.drawable.ref_flag3
                                "+993" -> R.drawable.ref_flag4
                                "+992" -> R.drawable.ref_flag5
                                else -> null
                            }
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(Color(0xffd9edff)).drawBehind {
                                    // Inset shadow: the lower edge is two dp closer to the light.
                                    fun shade(alpha: Int) = Color(0xff3999e9).copy(alpha = alpha / 255f)
                                    val side = 7.dp.toPx()
                                    val bottom = 9.dp.toPx()
                                    val top = 5.dp.toPx()
                                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, shade(5), shade(26), shade(63), shade(107)), size.height-bottom, size.height))
                                    drawRect(Brush.verticalGradient(listOf(shade(35), shade(19), shade(9), shade(3), Color.Transparent),0f,top))
                                    val edge = listOf(shade(75), shade(44), shade(19), shade(5), Color.Transparent)
                                    drawRect(Brush.horizontalGradient(edge,0f,side))
                                    drawRect(Brush.horizontalGradient(edge.asReversed(),size.width-side,size.width))
                                }
                                .clickable { selection = id }.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                if (flag != null) Image(painterResource(flag),null,Modifier.size(58.dp).clip(CircleShape),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                else CustomerLabel(prefix, Modifier.heightIn(min = 58.dp), bold = true)
                                CustomerLabel(name, Modifier.padding(top = 7.dp), 16, color = Color(0xff157ccc))
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (countries.isEmpty() && !markets.loading && markets.error == null) CustomerLabel("کشوری برای این خدمت فعال نیست.")
            }
            StorePaging(markets)
        }
        return
    }
    saved.SaveableStateProvider(selected.id){
        val networks=rememberCatalogWindow(state,"telecom_providers",mapOf("for_game" to selected.id))
        var provider by rememberSaveable{mutableStateOf("")}
        var phone by rememberSaveable{mutableStateOf("")}
        val direct=kind=="voice"||kind=="sms"
        var offers by rememberSaveable{mutableStateOf(direct)}
        androidx.activity.compose.BackHandler(offers){if(direct)reset() else offers=false}
        if(!offers){
            val choices=networks.rows.mapNotNull{it.provider}.filter{it.isActive && selected.acceptsNetwork(it.id)}.map{op->
                CarrierOption(op.persianName,referenceProviderArtwork(op.code),provider==op.id,{provider=op.id; offers=true},logoUrl=catalogArtworkUrl(op.logoKey))
            }
            Box(Modifier.safeDrawingPadding()){
                OperatorPage(choices,phone,{phone=it},::reset,null,{offers=true},heading=selected.name,country=selected.countryName,prefix=selected.dialPrefix, direct = true) {
                    StorePaging(networks)
                    TextButton(onClick = { provider = ""; offers = true }) { CustomerLabel("همهٔ شبکه‌ها", color = LinkBlue) }
                }
            }
        }else GameDetailsScreen(state,selected.id,{if(direct)reset() else offers=false},{favorite(selected.id)},{buy(it,phone)},provider, phone, { phone = it })
    }
}
