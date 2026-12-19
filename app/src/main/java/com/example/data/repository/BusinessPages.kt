package com.example.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import com.example.data.local.*
import com.example.data.remote.*
import com.example.domain.model.*
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import io.ktor.http.formUrlEncode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable data class BusinessCursor(val at: String, val id: String)
data class BusinessPage<T>(val rows: List<T>, val next: BusinessCursor?)
data class CustomerRow(val user: UserProfile, val wallet: Wallet?)
@Serializable private data class RawBusinessPage(val rows: List<JsonObject>, val next: BusinessCursor? = null)

/** One 50-row window. Room retains visited pages; neither network nor UI requires a full table. */
class BusinessPages(private val dao: ArianaDao, private val online: suspend () -> Boolean) {
    val catalog=CatalogPages(dao,online)
    private val mutableChanges=kotlinx.coroutines.flow.MutableStateFlow(0L)
    val changes:kotlinx.coroutines.flow.StateFlow<Long> = mutableChanges
    internal fun invalidate(){mutableChanges.value=mutableChanges.value+1}
    private suspend fun remote(table: String, params: Map<String,String>, cursor: BusinessCursor?): RawBusinessPage {
        JahanApi.awaitInitialization()
        val session=checkNotNull(JahanApi.currentSessionOrNull())
        val query=Parameters.build {
            params.filterValues { it.isNotBlank() }.forEach { (k,v)->append(k,v) }
            cursor?.let { append("after_at",it.at);append("after_id",it.id) }
        }.formUrlEncode()
        val reply=JahanApi.request(HttpMethod.Get,"/api/pages/$table?$query").decodeAs<RawBusinessPage>()
        check(JahanApi.currentSessionOrNull()?.sessionId==session.sessionId) { "نشست تغییر کرده است." }
        check(reply.rows.size<=50)
        return reply
    }

    internal suspend fun arrivalPages(since: Long?, consume: (List<ManagerOrderArrival>)->Unit) = withContext(Dispatchers.IO) {
        JahanApi.awaitInitialization()
        val session=checkNotNull(JahanApi.currentSessionOrNull())
        var cursor: BusinessCursor?=null
        do {
            val query=Parameters.build {
                since?.let { append("since_ms",it.toString()) }
                cursor?.let { append("after_at",it.at);append("after_id",it.id) }
            }.formUrlEncode()
            val page=JahanApi.request(HttpMethod.Get,"/api/manager/order-arrivals?$query").decodeAs<RawBusinessPage>()
            check(JahanApi.currentSessionOrNull()?.sessionId==session.sessionId)
            check(page.rows.size<=250 && (page.next==null||page.next!=cursor))
            consume(page.rows.map { row->ManagerOrderArrival(row.getValue("id").jsonPrimitive.content,
                row.getValue("at").jsonPrimitive.content.serverEpochMs(),row.getValue("open").jsonPrimitive.boolean) })
            cursor=page.next
        }while(cursor!=null)
    }

    suspend fun users(params: Map<String,String>, cursor: BusinessCursor?): BusinessPage<CustomerRow> = withContext(Dispatchers.IO) {
        if(online()) {
            val page=remote("profiles",params,cursor)
            val dto=page.rows.map { JahanApi.json.decodeFromJsonElement<SupabaseProfileDto>(it) }
            val users=dto.map { it.pageEntity() }
            dao.insertUsers(users)
            dao.insertWallets(dto.mapNotNull { it.wallet?.pageEntity() })
            BusinessPage(users.mapIndexed { i,u -> CustomerRow(u.toDomain(),dto[i].wallet?.pageEntity()?.toDomain()) },page.next)
        } else {
            val rows=dao.userPage(cachedQuery("profiles",params,cursor))
            val wallets=dao.walletsForUsers(rows.take(50).map { it.id }).associateBy { it.userId }
            cachedPage(rows,{it.id},{it.createdAtEpochMs}) { CustomerRow(it.toDomain(),wallets[it.id]?.toDomain()) }
        }
    }
    suspend fun orders(params: Map<String,String>, cursor: BusinessCursor?): BusinessPage<Order> = withContext(Dispatchers.IO) {
        if(online()) {
            val page=remote("orders",params,cursor)
            val rows=page.rows.map { JahanApi.json.decodeFromJsonElement<SupabaseOrderDto>(it).pageEntity() }
            dao.upsertOrders(rows);BusinessPage(rows.mapIndexed { i,row -> row.toDomain().copy(receiptInfo=page.rows[i]["receipt"]?.toString()) },page.next)
        } else cachedPage(dao.orderPage(cachedQuery("orders",params,cursor)),{it.id},{it.createdAtEpochMs}) { it.toDomain() }
    }
    suspend fun ledger(params: Map<String,String>, cursor: BusinessCursor?): BusinessPage<LedgerTransaction> = withContext(Dispatchers.IO) {
        if(online()) {
            val page=remote("ledger_transactions",params,cursor)
            val rows=page.rows.map { JahanApi.json.decodeFromJsonElement<SupabaseLedgerDto>(it).pageEntity() }
            dao.upsertLedgerEntries(rows);BusinessPage(rows.map { it.toDomain() },page.next)
        } else cachedPage(dao.ledgerPage(cachedQuery("ledger_transactions",params,cursor)),{it.id},{it.createdAtEpochMs}) { it.toDomain() }
    }
    suspend fun deposits(params: Map<String,String>, cursor: BusinessCursor?): BusinessPage<DepositRequest> = withContext(Dispatchers.IO) {
        if(online()) {
            val page=remote("deposit_requests",params,cursor)
            val rows=page.rows.map { JahanApi.json.decodeFromJsonElement<SupabaseDepositDto>(it).pageEntity() }
            dao.upsertDepositRequests(rows);BusinessPage(rows.map { it.toDomain() },page.next)
        } else cachedPage(dao.depositPage(cachedQuery("deposit_requests",params,cursor)),{it.id},{it.createdAtEpochMs}) { it.toDomain() }
    }
    suspend fun notifications(params: Map<String,String>, cursor: BusinessCursor?): BusinessPage<AppNotification> = withContext(Dispatchers.IO) {
        if(online()) {
            val page=remote("notifications",params,cursor)
            val rows=page.rows.map { JahanApi.json.decodeFromJsonElement<SupabaseNotificationDto>(it).pageEntity() }
            dao.upsertNotifications(rows);BusinessPage(rows.map { it.toDomain() },page.next)
        } else cachedPage(dao.notificationPage(cachedQuery("notifications",params,cursor)),{it.id},{it.createdAtEpochMs}) { it.toDomain() }
    }
    suspend fun history(params: Map<String,String>, cursor: BusinessCursor?): BusinessPage<OrderStatusHistoryItem> = withContext(Dispatchers.IO) {
        if(online()) {
            val page=remote("order_status_history",params,cursor)
            val rows=page.rows.map { JahanApi.json.decodeFromJsonElement<SupabaseOrderHistoryDto>(it).pageEntity() }
            dao.insertOrderHistories(rows);BusinessPage(rows.map { it.toDomain() },page.next)
        } else cachedPage(dao.historyPage(cachedQuery("order_status_history",params,cursor)),{it.id},{it.createdAtEpochMs}) { it.toDomain() }
    }
}

private fun <E,T> cachedPage(rows: List<E>,id:(E)->String,at:(E)->Long,convert:(E)->T): BusinessPage<T> {
    val visible=rows.take(50)
    return BusinessPage(visible.map(convert),if(rows.size>50)visible.last().let { BusinessCursor(at(it).toString(),id(it)) } else null)
}
internal fun cachedQuery(resource: String, params: Map<String,String>, cursor: BusinessCursor?): SimpleSQLiteQuery {
    val table=if(resource=="profiles")"users" else resource
    require(table in setOf("users","orders","ledger_transactions","deposit_requests","notifications","order_status_history"))
    val columns=mapOf("id" to "id","user_id" to "userId","order_id" to "orderId","status" to "status","service_type" to "serviceType","type" to "type","is_read" to "isRead")
    val where=mutableListOf<String>();val args=mutableListOf<Any>()
    for((key,value) in params.filterValues { it.isNotBlank() })when(key) {
        "q" -> {
            val fields=when(resource) {
                "profiles" -> listOf("fullName","phone","email")
                "orders" -> listOf("orderNumber","productTitle","packageLabel","recipientId")
                "ledger_transactions" -> listOf("referenceId","notes","amountMinor")
                else -> error("Unsupported search")
            }
            val term="%"+value.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"
            where += fields.joinToString(" OR ","(",")") { "CAST($it AS TEXT) LIKE ? ESCAPE '\\'" }
            repeat(fields.size) { args += term }
        }
        "from","until" -> { where += "createdAtEpochMs"+(if(key=="from")">=?" else "<?");args += value.serverEpochMs() }
        "recipient" -> {
            where += "EXISTS(SELECT 1 FROM orders o WHERE o.orderNumber=$table.referenceId AND o.recipientId LIKE ? ESCAPE '\\')"
            args += "%"+value.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"
        }
        "direction" -> { require(value in setOf("credit","debit"));where += "isCredit=?";args += if(value=="credit")1 else 0 }
        else -> {
            val column=checkNotNull(columns[key])
            if(key=="status" && value=="open")where += "status IN ('pending','processing')"
            else {where += "$column=?";args += if(key=="is_read") {if(value=="true")1 else 0} else value}
        }
    }
    val asc=resource=="order_status_history"
    cursor?.let {
        val time=it.at.toLongOrNull()?:it.at.serverEpochMs()
        where += "(createdAtEpochMs "+(if(asc)">" else "<")+" ? OR (createdAtEpochMs=? AND id>?))"
        args += time;args += time;args += it.id
    }
    return SimpleSQLiteQuery("SELECT * FROM $table"+(if(where.isEmpty())"" else where.joinToString(" AND "," WHERE "))+
        " ORDER BY createdAtEpochMs "+(if(asc)"ASC" else "DESC")+",id ASC LIMIT 51",args.toTypedArray())
}

internal fun SupabaseProfileDto.pageEntity()=UserEntity(id,fullName,phone,email,"",role,currency,isActive,avatarUrl,createdAt?.serverEpochMs()?:System.currentTimeMillis())
internal fun SupabaseWalletDto.pageEntity()=WalletEntity(id,userId,currency,balanceMinor,System.currentTimeMillis())
internal fun SupabaseOrderDto.pageEntity()=OrderEntity(id,orderNumber,userId,productId,productTitle,packageLabel,serviceType,recipientId,notes,currency,priceMinor,status,rejectionReason,idempotencyKey,imageKey,createdAt.serverEpochMs(),updatedAt.serverEpochMs(),receipt?.toString())
internal fun SupabaseLedgerDto.pageEntity()=LedgerTransactionEntity(id,userId,walletId,type,amountMinor,direction=="credit",currency,balanceBeforeMinor,balanceAfterMinor,referenceId,description,createdBy.takeIf { it.isNotBlank() },idempotencyKey,createdAt.serverEpochMs())
internal fun SupabaseDepositDto.pageEntity()=DepositRequestEntity(id,userId,userName,currency,amountMinor,paymentReference,notes,receiptUrl,status,adminNote,createdAt.serverEpochMs(),reviewedAt?.serverEpochMs())
internal fun SupabaseNotificationDto.pageEntity()=NotificationEntity(id,userId,title,body,type,isRead,createdAt.serverEpochMs())
internal fun SupabaseOrderHistoryDto.pageEntity()=OrderStatusHistoryEntity(id,orderId,fromStatus,toStatus,changedBy,note,createdAt.serverEpochMs())
