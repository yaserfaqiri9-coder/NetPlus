package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.GameService
import com.example.domain.model.ProductPackage
import com.example.domain.model.ServiceType
import com.example.ui.ArianaAppUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography

/** Reference destinations are filters over the real catalog, never seeded sale offers. */
@Composable
fun ReferenceCategoryScreen(state: ArianaAppUiState, index: Int, onBack: () -> Unit,
    onOpenGame: (String) -> Unit, onBuy: (ProductPackage, String?) -> Unit,
    onRecharge: (String, Long?, String?) -> Unit) {
    if(index == 0) { InternetPackagesScreen(state,onBack,{ onBuy(it,null) },{ product, recipient -> onBuy(product,recipient) }); return }
    val titles = listOf("بسته‌های انترنت","تماس رایگان","شبکه‌های اجتماعی","شارژ موبایل","سکه‌های بازی","پابجی موبایل","تماس بین‌المللی","ابزارهای آنلاین","خدمات دیگر","کارت وای‌فای")
    val countries = listOf("افغانستان","ایران","ترکیه","عراق","ترکمنستان","تاجیکستان")
    val flags = listOf(R.drawable.ref_flag0,R.drawable.ref_flag1,R.drawable.ref_flag2,R.drawable.ref_flag3,R.drawable.ref_flag4,R.drawable.ref_flag5)
    val needsCountry = index in listOf(1,3,6)
    var country by rememberSaveable(index) { mutableIntStateOf(if(needsCountry) -1 else 0) }
    BackHandler(needsCountry && country >= 0) { country = -1 }
    if(index == 3 && country == 0) {
        MobileRechargeScreen(state,{ country = -1 },onRecharge); return
    }
    val gameWindow=rememberCatalogWindow(state,"games",mapOf("is_active" to "true","section" to index.toString()),enabled=country==0)
    val matches = gameWindow.rows.mapNotNull{it.game}.filter { game ->
        val name = "${game.name} ${game.subtitle} ${game.description}".lowercase()
        game.isActive && country == 0 && when(index) {
            1 -> game.serviceType == ServiceType.DIGITAL_SERVICE && listOf("تماس رایگان","free call","free voice").any(name::contains)
            6 -> game.serviceType == ServiceType.DIGITAL_SERVICE && listOf("بین‌المللی","international").any(name::contains)
            2 -> game.serviceType == ServiceType.DIGITAL_SERVICE && listOf("telegram","instagram","تلگرام","اجتماعی","social").any(name::contains)
            4 -> game.serviceType == ServiceType.GAME_TOPUP
            5 -> "pubg" in name || "پابجی" in name
            7 -> game.serviceType == ServiceType.DIGITAL_SERVICE && listOf("ابزار","tool","online","آنلاین").any(name::contains)
            8 -> game.serviceType == ServiceType.DIGITAL_SERVICE
            9 -> "wifi" in name || "وای" in name
            else -> false
        }
    }
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).statusBarsPadding()) {
        AppHeader(title = if(needsCountry && country < 0) "انتخاب کشور" else titles.getOrElse(index) { "خدمات" },
            showBack = true, onBack = { if(needsCountry && country >= 0) country = -1 else onBack() })
        Spacer(Modifier.height(8.dp))
        if(country==0)BusinessPageControls(gameWindow)
        if(needsCountry && country < 0) Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            ReferencePanel {
                countries.indices.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { i ->
                            Surface(Modifier.weight(1f).heightIn(min = 112.dp).clickable { country = i },
                                color = ArianaColors.Surface, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp,ArianaColors.Border)) {
                                Column(Modifier.padding(14.dp),horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Image(painterResource(flags[i]),countries[i],Modifier.size(72.dp,48.dp).clip(RoundedCornerShape(6.dp)))
                                    Text(countries[i],style = ArianaTypography.BodyMedium)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        } else if(matches.isEmpty()) Box(Modifier.padding(16.dp)) {
            EmptyState("موردی برای نمایش نیست", "برای این انتخاب خدمتی در کاتالوگ موجود نیست.")
        } else LazyVerticalGrid(GridCells.Fixed(4),contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),verticalArrangement = Arrangement.spacedBy(19.dp)) {
            items(matches,key = GameService::id,contentType={"service"}) { game -> GameCard(game,{ onOpenGame(game.id) }, tallMode = true) }
        }
    }
}
