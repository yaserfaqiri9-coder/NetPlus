package com.example.ui.components

import androidx.compose.runtime.Composable
import com.example.data.repository.*
import com.example.ui.ArianaAppUiState

@Composable
internal fun rememberCatalogWindow(state:ArianaAppUiState,table:String,params:Map<String,String> = emptyMap(),enabled:Boolean=true):BusinessWindow<CatalogEntry> {
    val fallback=when(table) {
        "catalog_products" -> state.products.map{p->CatalogEntry(product=p,game=state.games.firstOrNull{it.id==p.gameId},provider=state.providers.firstOrNull{it.id==p.providerId})}
        "games" -> state.games.map{g->CatalogEntry(game=g,category=state.categories.firstOrNull{it.id==g.categoryId})}
        "telecom_providers" -> state.providers.map{CatalogEntry(provider=it)}
        "categories" -> state.categories.map{CatalogEntry(category=it)}
        "banners" -> state.banners.map{CatalogEntry(banner=it)}
        else -> error("Unsupported catalog")
    }
    return rememberBusinessWindow(state,Triple(table,params,enabled),fallback){source,cursor->
        if(enabled)source.catalog.read(table,params,cursor) else BusinessPage(emptyList(),null)
    }
}
internal fun ArianaAppUiState.withCatalogRows(rows:List<CatalogEntry>) = copy(
    products=rows.mapNotNull{it.product},
    games=(rows.mapNotNull{it.game}+games).distinctBy{it.id},
    providers=(rows.mapNotNull{it.provider}+providers).distinctBy{it.id},
    categories=(rows.mapNotNull{it.category}+categories).distinctBy{it.id}
)
