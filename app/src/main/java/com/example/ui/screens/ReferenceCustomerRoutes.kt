package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.Send
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.R
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.components.rememberCatalogWindow
import com.example.ui.components.withCatalogRows
import com.example.ui.navigation.*

internal fun GameService.packageMarket():String = when {
    marketKind.isNotBlank() -> marketKind
    id=="svc_jn_sms" || "پیامک" in name || "پیامپ" in name || name.contains("sms",true) -> "sms"
    id=="svc_jn_voice" || "مکالمه" in name || "تماس" in name -> "voice"
    else -> ""
}

internal fun GameService.tile(navigate:(Any)->Unit):CatalogTile {
    val art = serviceArtwork()
    val target=if(packageMarket() in listOf("voice","sms")) RouteGameDetails(id) else when(serviceType){
        ServiceType.MOBILE_RECHARGE->RouteMobileRecharge
        ServiceType.INTERNET_PACKAGE->RouteInternetPackages
        else->RouteGameDetails(id)
    }
    return CatalogTile(name,art,com.example.data.remote.catalogArtworkUrl(imageKey)){navigate(target)}
}

// Hawala is a separate shortcut. Catalog entries keep the order assigned in the panel.
internal fun List<GameService>.serviceTiles(navigate: (Any) -> Unit): List<CatalogTile> =
    filterNot { it.isCountryPackage() }.map { it.tile(navigate) }.toMutableList().apply {
        add(minOf(size, 10), CatalogTile("حواله", R.drawable.jn_transfer) { navigate(RouteHawala) })
    }

@Composable
internal fun LiveHome(state:ArianaAppUiState,user:UserProfile,navigate:(Any)->Unit) {
    Storefront(state, user, navigate)
}

@Composable
internal fun LiveCategories(state:ArianaAppUiState,back:()->Unit,navigate:(Any)->Unit,refresh:()->Unit){
    val gameWindow=rememberCatalogWindow(state,"games",mapOf("is_active" to "true"))
    val services = gameWindow.rows.filter { it.category?.isActive != false }.mapNotNull { it.game }
        .filter { it.isActive }.distinctBy { it.id }
    Page("همهٔ خدمات", back) {
        if (!state.isOnline) CustomerOffline(state.localPrefs.lastSyncEpochMs)
        StoreTiles(services.serviceTiles(navigate))
        StorePaging(gameWindow)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            androidx.compose.material3.TextButton(onClick = { navigate(RouteSearch) }) { CustomerLabel("جستجوی بسته‌ها", color = LinkBlue) }
            androidx.compose.material3.TextButton(enabled = !gameWindow.loading, onClick = { gameWindow.refresh(); refresh() }) {
                CustomerLabel("تازه‌سازی خدمات", color = LinkBlue)
            }
        }
    }
}

@Composable
internal fun LiveMenu(back:()->Unit,navigate:(Any)->Unit,onLogout:(()->Unit)?=null) {
    CustomerAccountMenu(back, navigate, onLogout)
}

@Composable
internal fun LiveWallet(state:ArianaAppUiState,user:UserProfile,back:()->Unit,charge:()->Unit,history:()->Unit){
    CustomerWallet(state, user, back, charge, history)
}

/** Navigation still uses the service id, artwork is never a pricing or routing key. */
internal fun GameService.serviceArtwork(): Int =
    com.example.ui.components.serviceIllustration(name, imageKey, marketKind.orEmpty()) ?: when (serviceType) {
        ServiceType.MOBILE_RECHARGE -> R.drawable.jn_recharge
        ServiceType.INTERNET_PACKAGE -> R.drawable.jn_internet
        ServiceType.GAME_TOPUP -> R.drawable.jn_games
        else -> R.drawable.jn_digital
    }
