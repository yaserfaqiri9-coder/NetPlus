package com.example.data.remote

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class HawalaSettings(val enabled: Boolean = false, val whatsapp: String = "", val imo: String = "", val revision: Int = 0)
@Serializable
data class HawalaRequest(
    val id: String, val sender_name: String, val sender_phone: String,
    val recipient_name: String, val recipient_phone: String, val destination_country: String,
    val destination_city: String, val amount: String, val currency: String,
    val description: String = "", val receipt_id: String, val status: String,
    val admin_note: String = "", val rejection_reason: String = "", val revision: Int,
    val created_at: String, val request_key: String = ""
)
@Serializable
data class HawalaHistory(val revision: Int, val status: String, val note: String = "", val reason: String = "", val created_at: String)
@Serializable
data class HawalaDetail(val request: HawalaRequest, val history: List<HawalaHistory>)
@Serializable
data class HawalaReport(val status: String, val currency: String, val count: String, val amount: String)
@Serializable
data class HawalaReceipt(val id: String, val mime: String, val size: Int)

object HawalaRemote {
    val currencies = listOf("AFN", "USD", "TOMAN", "EUR", "PKR", "AED", "TRY", "IRR")
    val statuses = linkedMapOf("pending" to "در انتظار بررسی", "approved" to "تأیید شده",
        "processing" to "در حال انجام", "completed" to "تکمیل شده", "rejected" to "رد شده")
    fun nextStatuses(status: String) = when (status) {
        "pending" -> listOf("approved", "rejected")
        "approved" -> listOf("processing", "rejected")
        "processing" -> listOf("completed", "rejected")
        else -> emptyList()
    }
    fun validAmount(value: String) = value.matches(Regex("(0|[1-9][0-9]{0,11})(\\.[0-9]{1,2})?")) && value.any { it in '1'..'9' }
    fun normalizedPhone(value: String): String {
        val digits = value.map { if(it in '۰'..'۹') '0'+(it-'۰') else if(it in '٠'..'٩') '0'+(it-'٠') else it }.joinToString("").replace(" ","")
        return when { digits.startsWith("00") -> "+"+digits.drop(2); digits.startsWith("07") && digits.length==10 -> "+93"+digits.drop(1); else -> digits }
    }
    fun validPhone(value: String) = value.matches(Regex("\\+[1-9][0-9]{6,14}"))
    suspend fun settings(): HawalaSettings = JahanApi.request(HttpMethod.Get,"/api/hawala/settings").decodeAs()
    suspend fun list(status: String="", currency: String="", query: String="", offset: Int=0): List<HawalaRequest> =
        JahanApi.request(HttpMethod.Get,"/api/hawala?status="+status.encodeURLParameter()+"&currency="+currency.encodeURLParameter()+"&q="+query.encodeURLParameter()+"&offset="+offset).decodeList()
    suspend fun detail(id: String): HawalaDetail = JahanApi.request(HttpMethod.Get,"/api/hawala/"+id).decodeAs()
    suspend fun submit(pending: JsonObject): HawalaRequest = JahanApi.request(HttpMethod.Post,"/api/hawala",pending).decodeAs()
    suspend fun review(row: HawalaRequest,status: String,note: String,reason: String): HawalaRequest =
        JahanApi.request(HttpMethod.Post,"/api/manager/hawala/"+row.id,buildJsonObject {
            put("revision",row.revision);put("status",status);put("note",note);put("reason",reason)
        }).decodeAs()
    suspend fun save(settings: HawalaSettings): HawalaSettings = JahanApi.request(HttpMethod.Post,"/api/manager/hawala/settings",
        JahanApi.json.encodeToJsonElement(settings).jsonObject).decodeAs()
    suspend fun report(status: String="", currency: String=""): List<HawalaReport> =
        JahanApi.request(HttpMethod.Get,"/api/manager/hawala/report?status="+status.encodeURLParameter()+"&currency="+currency.encodeURLParameter()).decodeList()
}
