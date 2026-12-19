package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppNotification
import com.example.ui.theme.ArianaTypography
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.Lifecycle

@Composable
internal fun NovatechCredit(expanded: Boolean = false) {
    val browser = LocalUriHandler.current
    var unavailable by remember { mutableStateOf(false) }
    fun open(path: String) {
        unavailable = runCatching {
            browser.openUri("https://novatechsoft.com/$path?utm_source=jahannet&utm_medium=app&utm_campaign=developer")
        }.isFailure
    }
    if (expanded) {
        CustomerGroup {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("نواتیک، سازندهٔ جهان نت", style = ArianaTypography.CardTitle)
                Text("برای کسب‌وکارتان اپلیکیشن، وب‌سایت یا سیستم مدیریتی می‌خواهید؟ با شرکت خدمات تکنالوژی نواتیک مشورت کنید.", style = ArianaTypography.Secondary)
                TextButton(onClick = { open("contact") }) { Text("درخواست مشاوره از نواتیک ↗") }
            }
        }
    } else {
        TextButton(onClick = { open("") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("طراحی و توسعه توسط نواتیک  ↗", style = ArianaTypography.Secondary)
        }
    }
    if (unavailable) Text("نشانی وب‌سایت نواتیک: novatechsoft.com")
}

internal fun AppNotification.isCustomerDecision(): Boolean {
    val label = (if (type == "hawala_status") body else title).replace('أ','ا').replace('ي','ی').replace('ك','ک').replace('‌',' ')
    if (type == "order_status" && (label.startsWith("تکمیل سفارش ") || label.startsWith("لغو سفارش "))) return true
    return when (type.lowercase()) {
        "order_completed", "order_cancelled", "order_rejected", "order_approved",
        "deposit_approved", "deposit_rejected", "hawala_approved", "hawala_rejected" -> true
        "order", "wallet", "deposit", "hawala", "hawala_status", "order_status", "deposit_status" ->
            listOf("تایید شد","تایید نشد","رد شد","تکمیل شد","لغو شد","لغو سفارش و استرداد وجه","لغو و وجه برگشت داده شد","پذیرفته شد").any { label.contains(it) }
        else -> false
    }
}

internal fun pendingDecisions(user: String, messages: List<AppNotification>, since: Long, seen: Set<String>) =
    messages.filter { it.userId == user && !it.isRead && it.createdAtEpochMs >= since &&
        it.id !in seen && it.isCustomerDecision() }.distinctBy { it.id }.sortedByDescending { it.createdAtEpochMs }

@Composable
internal fun CustomerDecisionAlert(user: String, messages: List<AppNotification>, enabled: Boolean, open: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val prefs = remember { context.getSharedPreferences("customer_alerts", Context.MODE_PRIVATE) }
    val since = remember(user, enabled) {
        prefs.getLong("start:$user", 0L).takeIf { it > 0 } ?: System.currentTimeMillis().also {
            prefs.edit().putLong("start:$user", it).apply()
        }
    }
    var active by remember(user) { mutableStateOf<List<AppNotification>>(emptyList()) }
    LaunchedEffect(user, messages, enabled, foreground) {
        if (!foreground) return@LaunchedEffect
        val seen = prefs.getStringSet("ids:$user", emptySet()).orEmpty()
        val fresh = pendingDecisions(user, messages, since, seen)
        if (!enabled) {
            active = emptyList()
            prefs.edit().putLong("start:$user", System.currentTimeMillis()).apply()
        }
        if (fresh.isNotEmpty()) {
            val ids = (fresh.map { it.id } + seen).toSet()
            prefs.edit().putStringSet("ids:$user", ids).apply()
            if (enabled) active = fresh + active
        }
    }
    if (!enabled || active.isEmpty() || active.first().userId != user) return
    // Only the system notification channel owns sound and vibration.
    AlertDialog(onDismissRequest = { active = emptyList() },
        title = { Text(if (active.size == 1) active.first().title else "نتیجهٔ درخواست‌ها") },
        text = { Text(if (active.size == 1) active.first().body else active.take(3).joinToString("\n") { it.title }, maxLines = 6) },
        confirmButton = { TextButton(onClick = { active = emptyList(); open() }) { Text("دیدن اعلان‌ها") } },
        dismissButton = { TextButton(onClick = { active = emptyList() }) { Text("بستن") } })
}
