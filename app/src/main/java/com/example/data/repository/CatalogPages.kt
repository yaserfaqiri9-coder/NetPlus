package com.example.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import com.example.data.local.*
import com.example.data.remote.*
import com.example.domain.model.*
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

data class CatalogEntry(
    val product:ProductPackage?=null,val game:GameService?=null,val provider:TelecomProvider?=null,
    val category:ServiceCategory?=null,val banner:Banner?=null
)
@Serializable private data class RawCatalogPage(val rows:List<JsonObject>,val next:BusinessCursor?=null)

/** Bounded network, decoding, cache lookup and UI windows. Catalog visibility never enables a sale. */
class CatalogPages(private val dao:ArianaDao,private val online:suspend()->Boolean) {
    suspend fun read(table:String,params:Map<String,String>,cursor:BusinessCursor?):BusinessPage<CatalogEntry> = withContext(Dispatchers.IO) {
        require(table in setOf("categories","banners","games","telecom_providers","catalog_products"))
        if(online()) {
            JahanApi.awaitInitialization()
            val session=checkNotNull(JahanApi.currentSessionOrNull())
            val query=Parameters.build {
                params.filterValues{it.isNotBlank()}.forEach{(k,v)->append(k,v)}
                cursor?.let{append("after_at",it.at);append("after_id",it.id)}
            }.formUrlEncode()
            val page=JahanApi.request(HttpMethod.Get,"/api/catalog-pages/$table?$query").decodeAs<RawCatalogPage>()
            check(JahanApi.currentSessionOrNull()?.sessionId==session.sessionId)
            check(page.rows.size<=50 && (page.next==null||page.next!=cursor))
            val products=mutableListOf<ProductPackageEntity>();val games=mutableListOf<GameServiceEntity>()
            val providers=mutableListOf<TelecomProviderEntity>();val categories=mutableListOf<CategoryEntity>();val banners=mutableListOf<BannerEntity>()
            val entries=page.rows.map { row->
                val product=if(table=="catalog_products")JahanApi.json.decodeFromJsonElement<SupabaseProductDto>(row).catalogEntity().also(products::add) else null
                val game=if(table=="games")JahanApi.json.decodeFromJsonElement<SupabaseGameDto>(row).catalogEntity().also(games::add)
                    else row["game"]?.takeUnless{it is JsonNull}?.let{JahanApi.json.decodeFromJsonElement<SupabaseGameDto>(it).catalogEntity().also(games::add)}
                val provider=if(table=="telecom_providers")JahanApi.json.decodeFromJsonElement<SupabaseProviderDto>(row).catalogEntity().also(providers::add)
                    else row["provider"]?.takeUnless{it is JsonNull}?.let{JahanApi.json.decodeFromJsonElement<SupabaseProviderDto>(it).catalogEntity().also(providers::add)}
                val category=if(table=="categories")JahanApi.json.decodeFromJsonElement<SupabaseCategoryDto>(row).catalogEntity().also(categories::add)
                    else row["category"]?.takeUnless{it is JsonNull}?.let{JahanApi.json.decodeFromJsonElement<SupabaseCategoryDto>(it).catalogEntity().also(categories::add)}
                val banner=if(table=="banners")JahanApi.json.decodeFromJsonElement<SupabaseBannerDto>(row).catalogEntity().also(banners::add) else null
                CatalogEntry(product?.toDomain(),game?.toDomain(),provider?.toDomain(),category?.toDomain(),banner?.toDomain())
            }
            check(JahanApi.currentSessionOrNull()?.sessionId==session.sessionId)
            dao.cacheCatalogWindow(categories.distinctBy{it.id},banners.distinctBy{it.id},games.distinctBy{it.id},providers.distinctBy{it.id},products)
            BusinessPage(entries,page.next)
        } else {
            val query=cachedCatalogQuery(table,params,cursor)
            val rows=when(table) {
                "catalog_products" -> {
                    val products=dao.catalogProductPage(query)
                    val games=dao.catalogGamesByIds(products.map{it.gameId}.distinct()).associateBy{it.id}
                    val providers=dao.catalogProvidersByIds(products.mapNotNull{it.providerId}.distinct()).associateBy{it.id}
                    products.map{CatalogEntry(product=it.toDomain(),game=games[it.gameId]?.toDomain(),provider=providers[it.providerId]?.toDomain())}
                }
                "games" -> {
                    val games=dao.catalogGamePage(query)
                    val categories=dao.catalogCategoriesByIds(games.map{it.categoryId}.distinct()).associateBy{it.id}
                    games.map{CatalogEntry(game=it.toDomain(),category=categories[it.categoryId]?.toDomain())}
                }
                "categories" -> dao.catalogCategoryPage(query).map{CatalogEntry(category=it.toDomain())}
                "banners" -> dao.catalogBannerPage(query).map{CatalogEntry(banner=it.toDomain())}
                else -> dao.catalogProviderPage(query).map{CatalogEntry(provider=it.toDomain())}
            }
            val visible=rows.take(50);val last=visible.lastOrNull()
            val next=if(rows.size>50&&last!=null)BusinessCursor(
                (last.product?.sortOrder?:last.category?.sortOrder?:last.banner?.sortOrder?:last.game?.homeOrder?:0).toString(),
                checkNotNull(last.product?.id?:last.game?.id?:last.category?.id?:last.banner?.id?:last.provider?.id)) else null
            BusinessPage(visible,next)
        }
    }
}
internal fun cachedCatalogQuery(resource:String,params:Map<String,String>,cursor:BusinessCursor?):SimpleSQLiteQuery {
    val table=when(resource){"catalog_products"->"products";"telecom_providers"->"providers";else->resource}
    require(table in setOf("products","games","providers","categories","banners"))
    val home=params["home"]=="true"||params.containsKey("market")
    val rank=if(home)"homeOrder" else "sortOrder"
    val sorted=home||table in setOf("products","categories","banners")
    val where=mutableListOf<String>();val args=mutableListOf<Any>()
    val columns=mapOf("id" to "id","game_id" to "gameId","provider_id" to "providerId","tab_group" to "tabGroup","is_active" to "isActive","is_archived" to "isArchived","category_id" to "categoryId")
    fun match(fields:List<String>,terms:List<String>) {
        where+=terms.flatMap{term->fields.map{field->args+="%"+term.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%";"coalesce($field,'') LIKE ? ESCAPE '\\'"} }.joinToString(" OR ","(",")")
    }
    if (params["is_active"] == "true" && params["id"].isNullOrBlank()) {
        if (table == "providers" && params["for_game"].isNullOrBlank())
            where += "t.id NOT GLOB 'prov_jn_country_*'"
        if (table == "games" && params["ids"].isNullOrBlank() && params["market"].isNullOrBlank() && "is_archived" !in params)
            where += "t.marketKind NOT IN ('internet','voice','sms')"
    }
    for((key,value) in params.filterValues{it.isNotBlank()})when(key) {
        "for_game" -> {
            require(table=="providers")
            where += """t.isActive=1 AND EXISTS(SELECT 1 FROM games m WHERE m.id=? AND m.isActive=1 AND
                CASE WHEN t.id GLOB 'prov_jn_country_*'
                  THEN m.marketKind IN ('internet','voice','sms') AND instr(t.id,'prov_jn_country_'||substr(m.dialPrefix,2)||'_')=1
                  ELSE m.id NOT GLOB 'svc_jn_market_*' AND EXISTS(SELECT 1 FROM products x WHERE x.providerId=t.id AND x.catalogVisible=1 AND x.gameId=m.id)
                END)"""
            args+=value
        }
        "market" -> {require(table=="games");where+="t.isActive=1 AND t.marketKind=?";args+=value}
        "home" -> {
            require(table=="games" && value=="true")
            where+="t.isPopular=1 AND t.isActive=1 AND EXISTS(SELECT 1 FROM categories c WHERE c.id=t.categoryId AND c.isActive=1)"
        }
        "visible" -> {require(table=="products"&&value=="true");where+="t.catalogVisible=1 AND g.isActive=1"}
        "provider_or_generic" -> {require(table=="products");where+="(t.providerId=? OR t.providerId IS NULL)";args+=value}
        "service_type" -> {where+=(if(table=="products")"g.marketKind='' AND g." else "t.")+"serviceType=?";args+=value}
        "category_slug" -> {where+="EXISTS(SELECT 1 FROM categories c WHERE c.id=t.categoryId AND c.slug=?)";args+=value}
        "ids" -> {val ids=value.split(',');require(ids.size<=100);where+="t.id IN ("+ids.joinToString(","){"?"}+")";args.addAll(ids)}
        "q" -> match(when(table){"products"->listOf("t.title","t.subtitle","t.description","t.amountLabel","g.name");"games"->listOf("t.name","t.subtitle","t.description");"providers"->listOf("t.name","t.persianName","t.code");else->listOf("t.title")},listOf(value.trim()))
        "duration" -> {require(table=="products");match(listOf("t.validityLabel","t.title"),checkNotNull(mapOf("1" to listOf("روز","daily"),"2" to listOf("هفت","weekly"),"3" to listOf("ماه","monthly"),"4" to listOf("شب","night"),"5" to listOf("نامحدود","unlimited"),"6" to listOf("ساعت","hour"),"7" to listOf("ترکیبی","combo","mixed"))[value]))}
        "section" -> {
            require(table=="games")
            val type=when(value){"1","2","6","7","8"->"other_service";"4"->"game_topup";else->null}
            if(type!=null){where+="t.serviceType=?";args+=type}
            val terms=when(value){"1"->listOf("تماس رایگان","free call","free voice");"2"->listOf("telegram","instagram","تلگرام","اجتماعی","social");"5"->listOf("pubg","پابجی");"6"->listOf("بین‌المللی","international");"7"->listOf("ابزار","tool","online","آنلاین");"9"->listOf("wifi","وای");else->null}
            terms?.let{match(listOf("t.name","t.subtitle","t.description"),it)}
        }
        else -> {val column=checkNotNull(columns[key]);where+="t.$column=?";args+=if(key=="is_active" || key=="is_archived"){require(value in setOf("true","false"));if(value=="true")1 else 0}else value}
    }
    cursor?.let {
        if(sorted){val at=it.at.toInt();where+="(t.$rank>? OR(t.$rank=? AND t.id>?))";args+=at;args+=at;args+=it.id}
        else {where+="t.id>?";args+=it.id}
    }
    val join=if(table=="products")" LEFT JOIN games g ON g.id=t.gameId" else ""
    return SimpleSQLiteQuery("SELECT t.* FROM $table t"+join+(if(where.isEmpty())"" else where.joinToString(" AND "," WHERE "))+
        " ORDER BY "+(if(sorted)"t.$rank ASC," else "")+"t.id ASC LIMIT 51",args.toTypedArray())
}
internal fun SupabaseCategoryDto.catalogEntity()=CategoryEntity(id,slug,title,type,sortOrder,isActive)
internal fun SupabaseBannerDto.catalogEntity()=BannerEntity(id,title,subtitle,badge,imageKey,targetGameId,sortOrder,isActive)
internal fun SupabaseGameDto.catalogEntity()=GameServiceEntity(id,categoryId,name,subtitle,description,imageKey,badgeText,serviceType,requiresPlayerId,isPopular,isActive,homeOrder,marketKind,countryName,dialPrefix,nationalLength,deliveryVerified,isArchived)
internal fun SupabaseProviderDto.catalogEntity()=TelecomProviderEntity(id,code,name,persianName,brandColorHex,isActive,logoKey)
internal fun SupabaseProductDto.catalogEntity()=ProductPackageEntity(id,gameId,providerId,title,subtitle,tabGroup,amountLabel,validityLabel,description,priceAfn,priceUsdMinor,priceToman,isActive,sortOrder,catalogVisible,imageKey,requiresPlayerId,isArchived)
