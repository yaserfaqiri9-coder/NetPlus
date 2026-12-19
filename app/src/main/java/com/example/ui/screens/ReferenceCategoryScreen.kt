package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ProductPackage
import com.example.domain.model.ServiceType
import com.example.ui.ArianaAppUiState
import com.example.ui.components.*
import com.example.ui.theme.ArianaColors

/** Reference destinations are filters over the real catalog, never seeded sale offers. */
@Composable
fun ReferenceCategoryScreen(state: ArianaAppUiState, index: Int, onBack: () -> Unit,
    onOpenGame: (String) -> Unit, onBuy: (ProductPackage, String?) -> Unit,
    onRecharge: (String, Long?, String?, String) -> Unit) {
    if(index == 0) { InternetPackagesScreen(state,onBack,{ onBuy(it,null) },{ product, recipient -> onBuy(product,recipient) }); return }
    val titles = listOf("بسته‌های انترنت","تماس رایگان","شبکه‌های اجتماعی","شارژ موبایل","سکه‌های بازی","پابجی موبایل","تماس بین‌المللی","ابزارهای آنلاین","خدمات دیگر","کارت وای‌فای")
    // Only Afghanistan has a source of offers. Never present countries that cannot load.
    if (index == 3) {
        MobileRechargeScreen(state, onBack, onRecharge)
        return
    }
    val gameWindow=rememberCatalogWindow(state,"games",mapOf("is_active" to "true","section" to index.toString()))
    val matches = gameWindow.rows.mapNotNull{it.game}.filter { game ->
        val name = "${game.name} ${game.subtitle} ${game.description}".lowercase()
        game.isActive && when(index) {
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
    Column(Modifier.fillMaxSize().background(ArianaColors.Background).safeDrawingPadding()) {
        CustomerHeader(titles.getOrElse(index) { "خدمات" }, onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
            if (matches.isEmpty() && !gameWindow.loading && gameWindow.error == null)
                CustomerEmpty("خدمتی یافت نشد", "در این بخش فعلاً خدمتی موجود نیست.", androidx.compose.material.icons.Icons.Outlined.SearchOff)
            StoreTiles(matches.map { game -> CatalogTile(game.name, game.serviceArtwork(),
                com.example.data.remote.catalogArtworkUrl(game.imageKey)) { onOpenGame(game.id) } })
            StorePaging(gameWindow)
        }
    }
}
