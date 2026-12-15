package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.*
import com.example.ui.ArianaAppUiState
import com.example.ui.components.BusinessPageControls
import com.example.ui.components.rememberCatalogWindow
import com.example.ui.components.withCatalogRows
import com.example.ui.components.rememberBusinessWindow
import com.example.ui.components.OfflineIndicator
import com.example.ui.components.formatPersianDateTime
import com.example.ui.components.TransactionRow
import com.example.ui.navigation.*

private fun GameService.tile(navigate:(Any)->Unit):CatalogTile {
    val art=com.example.ui.components.drawableForImageKey(imageKey) ?: when {
        name.contains("PUBG",true)||name.contains("پابجی")->R.drawable.af_pubg
        serviceType==ServiceType.MOBILE_RECHARGE -> R.drawable.ref_charge
        serviceType==ServiceType.INTERNET_PACKAGE -> R.drawable.ref_wifi
        else -> R.drawable.ref_other
    }
    val target=when(serviceType){
        ServiceType.MOBILE_RECHARGE->RouteMobileRecharge
        ServiceType.INTERNET_PACKAGE->RouteInternetPackages
        else->RouteGameDetails(id)
    }
    return CatalogTile(name,art,com.example.data.remote.catalogArtworkUrl(imageKey)){navigate(target)}
}

@Composable
internal fun LiveHome(state:ArianaAppUiState,user:UserProfile,navigate:(Any)->Unit) {
    val wallet=state.wallet
    val currency=wallet?.currency?:user.currency
    ReferenceFrame(Modifier.safeDrawingPadding()) {
        CustomerHome(user.fullName,if(user.role==UserRole.ADMIN)"مدیر" else "مشتری",null,{
            if(user.avatarUrl.isNullOrBlank()) Art(R.drawable.jahan_orbit,40)
            else AsyncImage(user.avatarUrl,user.fullName,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        },{navigate(RouteIdentity)},currency.symbolLabel,wallet?.let{formatCurrencyAmount(it.balanceMinor,currency)}?:"—",
            wallet?.balanceMinor==0L,listOf("کیف پول" to {navigate(RouteWallet)}),
            state.banners.filter{it.isActive}.map{b->HomeStory(b.title,null){navigate(RouteGameDetails(b.targetGameId))}},
            (listOf(CatalogTile("حواله",R.drawable.ref_transfer){navigate(RouteHawala)}) + state.games.filter{it.isActive}.take(5).map{it.tile(navigate)}),{navigate(RouteServices)}) {
            if(!state.isOnline) OfflineIndicator(lastSyncEpochMs=state.localPrefs.lastSyncEpochMs)
        }
    }
}

@Composable
internal fun LiveCategories(state:ArianaAppUiState,back:()->Unit,navigate:(Any)->Unit,refresh:()->Unit){
    val gameWindow=rememberCatalogWindow(state,"games",mapOf("is_active" to "true"))
    val pageState=state.withCatalogRows(gameWindow.rows)
    val services=gameWindow.rows.mapNotNull{it.game}.filter{it.isActive}
    val categories=pageState.categories.filter{it.isActive}.sortedBy{it.sortOrder}
    val grouped=categories.mapNotNull { category ->
        services.filter{it.categoryId==category.id}.takeIf{it.isNotEmpty()}?.let{CatalogGroup(category.title,it.map{g->g.tile(navigate)})}
    }
    val remaining=services.filter{game->pageState.categories.none{it.id==game.categoryId}}
    val groups=listOf(CatalogGroup("حواله",listOf(CatalogTile("حواله",R.drawable.ref_transfer){navigate(RouteHawala)}))) + grouped + if(remaining.isEmpty())emptyList() else listOf(CatalogGroup("محصولات دیگر",remaining.map{it.tile(navigate)}))
    ReferenceFrame(Modifier.safeDrawingPadding()) {
        Column {
            BusinessPageControls(gameWindow)
            CategoryPage(groups,(state.actionInProgress||gameWindow.loading)&&groups.isEmpty(),back,LocalCustomerHome.current,
                null,refresh={gameWindow.refresh();refresh()})
        }
    }
}

@Composable
internal fun LiveMenu(back:()->Unit,navigate:(Any)->Unit,onLogout:(()->Unit)?=null){
    ReferenceFrame(Modifier.safeDrawingPadding()){
        AccountMenu(back,LocalCustomerHome.current,{index->
            when(index){
                0 -> ({navigate(RouteIdentity)})
                6 -> ({navigate(RouteOrders)})
                11 -> ({navigate(RouteSettingsSupport("support"))})
                else -> null
            }
        }){
            if(onLogout!=null) TextButton(onClick=onLogout){Label("خروج از حساب مشتری")}
            listOf("حواله" to RouteHawala,"حساب کاربری" to RouteProfile,"کیف پول" to RouteWallet,
                "اعلان‌ها" to RouteNotifications,"گزارش مالی" to RouteFinance,"همهٔ بسته‌ها" to RouteSearch).forEach{(label,route)->
                TextButton(onClick={navigate(route)}){Label(label)}
            }
        }
    }
}

@Composable
internal fun LiveWallet(state:ArianaAppUiState,user:UserProfile,back:()->Unit,charge:()->Unit,history:()->Unit){
    val wallet=state.wallet
    val currency=wallet?.currency?:user.currency
    val params=mapOf("user_id" to user.id)
    val deposits=rememberBusinessWindow(state,Pair("wallet-deposits",user.id),state.userDeposits){source,cursor->source.deposits(params,cursor)}
    ReferenceFrame(Modifier.safeDrawingPadding()) {
        WalletOverview(currency.symbolLabel,wallet?.let{formatCurrencyAmount(it.balanceMinor,currency)}?:"—",
            wallet?.balanceMinor==0L,charge.takeIf{state.isOnline},null,null,history,back,LocalCustomerHome.current){
            if(!state.isOnline) OfflineIndicator(lastSyncEpochMs=state.localPrefs.lastSyncEpochMs)
            BusinessPageControls(deposits)
            deposits.rows.forEach{request ->
                Label(formatCurrencyAmount(request.amountMinor,request.currency)+" · "+request.status.persianLabel)
                Label(request.paymentReference,size=14)
                request.adminNote?.takeIf { it.isNotBlank() }?.let { Label(it,size=14) }
                Label(formatPersianDateTime(request.createdAtEpochMs),size=14)
            }
            if(state.userLedger.isEmpty()) BlankResult(R.drawable.af_empty_wallet,208,170)
            else state.userLedger.take(10).forEach{TransactionRow(it)}
        }
    }
}

