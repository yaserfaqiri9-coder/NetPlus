package com.example

import android.Manifest
import android.app.*
import android.app.job.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.data.remote.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import android.media.AudioAttributes
import android.media.RingtoneManager
import android.provider.Settings
import com.example.data.local.UserPreferencesStore
import kotlinx.coroutines.flow.first
import java.util.UUID

/** One event identifier and one Android surface for FCM, foreground and recovery. */
object OrderAlerts {
    const val CHANNEL = "orders-v1"
    private val lock = Mutex()
    private val guard = Any()
    val destination = MutableStateFlow<Pair<String,String>?>(null)
    private fun prefs(c: Context) = c.getSharedPreferences("order_alerts", Context.MODE_PRIVATE)

    fun channel(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = c.getSystemService(NotificationManager::class.java)
        // Android owns the user's previous channel settings. Never replace a muted channel.
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"پیام‌ها و سفارش‌های جهان نت",
            NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),attrs)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
    }
    fun openSettings(c: Context) {
        channel(c)
        val intent = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName).putExtra(Settings.EXTRA_CHANNEL_ID,CHANNEL)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:" + c.packageName))
        c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun schedule(context: Context) {
        channel(context)
        val service=context.getSystemService(JobScheduler::class.java)
        if(service.getPendingJob(718)==null)service.schedule(JobInfo.Builder(718,ComponentName(context,OrderAlertsJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build())
    }
    fun clear(context: Context) = synchronized(guard) {
        destination.value = null
        prefs(context).edit().remove("binding").remove("session").remove("owner").remove("registered").commit()
        context.getSystemService(NotificationManager::class.java).cancelAll()
        context.getSystemService(JobScheduler::class.java).cancel(718)
    }
    fun allowed(c: Context): Boolean {
        if (Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return false
        val manager=c.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT<26 ||
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)
    }
    suspend fun configure(c: Context, enabled: Boolean) {
        JahanApi.awaitInitialization()
        val session=JahanApi.currentSessionOrNull() ?: return
        val owner=session.user.id
        if (!enabled) {
            clear(c)
            runCatching { JahanApi.request(io.ktor.http.HttpMethod.Post,"/api/push/unregister",kotlinx.serialization.json.buildJsonObject {}) }
            return
        }
        schedule(c)
        if (!allowed(c)) return
        val binding = synchronized(guard) {
            if (JahanApi.currentSessionOrNull()?.sessionId!=session.sessionId) return
            val p=prefs(c)
            if(p.getString("session",null)!=session.sessionId || p.getString("binding",null)==null) {
                clear(c)
                p.edit().putString("session",session.sessionId).putString("owner",owner)
                    .putString("binding",UUID.randomUUID().toString()).putLong("since",System.currentTimeMillis()).commit()
                schedule(c)
            }
            p.getString("binding",null) ?: return
        }
        try { JahanPush.register(c,session,binding) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Registration is retried separately from inbox recovery. */ }
    }

    internal fun show(c: Context, owner: String, binding: String, event: String, order: String?) = synchronized(guard) {
        val p=prefs(c)
        val current=JahanApi.currentSessionOrNull() ?: return@synchronized
        if (!allowed(c) || current.user.id!=owner || p.getString("session",null)!=current.sessionId ||
            p.getString("binding",null)!=binding || p.getString("owner",null)!=owner ||
            runCatching { UUID.fromString(event) }.isFailure) return@synchronized
        val seen=p.getStringSet(owner, emptySet()).orEmpty()
        if (event in seen) return@synchronized
        val intent=Intent(c,MainActivity::class.java).setAction("inbox."+event).putExtra("account",owner)
            .putExtra("order",order.orEmpty()).putExtra("binding",binding).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap=PendingIntent.getActivity(c,0,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b=NotificationCompat.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("جهان نت").setContentText("پیام تازه دارید. برای مشاهده وارد حساب خود شوید.")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(tap)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOnlyAlertOnce(true).setAutoCancel(true)
        if(Build.VERSION.SDK_INT<26) b.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        c.getSystemService(NotificationManager::class.java).notify(event,1,b.build())
        p.edit().putStringSet(owner,(seen + event).toList().takeLast(4000).toSet()).commit()
    }
    fun validTap(c:Context,i:Intent) = i.getStringExtra("binding")?.let { it == prefs(c).getString("binding",null) } == true
    suspend fun receive(c:Context,data:Map<String,String>) {
        JahanApi.awaitInitialization()
        if(!UserPreferencesStore(c).preferences.first().notificationsEnabled) return
        val owner=JahanApi.currentUserOrNull()?.id ?: return
        channel(c)
        show(c,owner,data["binding"] ?: return,data["event"] ?: return,data["order"]?.takeIf { it.isNotBlank() })
    }
    suspend fun listen(context:Context){
        while(currentCoroutineContext().isActive){
            val owner=JahanApi.currentUserOrNull()?.id
            if(owner==null){delay(5000);continue}
            try{
                val reply=JahanApi.request(io.ktor.http.HttpMethod.Get,"/api/order-events")
                if(owner==JahanApi.currentUserOrNull()?.id && org.json.JSONObject(reply.data).optBoolean("changed"))sync(context)
                delay(400)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){delay(30000)}
        }
    }
    suspend fun sync(context:Context)=lock.withLock {
        JahanApi.awaitInitialization()
        val user=JahanApi.currentUserOrNull()?.id?:return@withLock
        val p=prefs(context)
        val binding=p.getString("binding",null) ?: return@withLock
        if(!allowed(context)||!UserPreferencesStore(context).preferences.first().notificationsEnabled)return@withLock
        val since=maxOf(p.getLong("since",Long.MAX_VALUE),System.currentTimeMillis()-86_400_000L)
        val events=mutableListOf<SupabaseNotificationDto>()
        do {
            val page=JahanApi.select("notifications",mapOf("user_id" to user,"is_read" to "false"),order="created_at.desc,id.asc",limit=100,offset=events.size).decodeList<SupabaseNotificationDto>()
            events.addAll(page)
            if(JahanApi.currentUserOrNull()?.id!=user)return@withLock
        }while(page.size==100 && page.last().createdAt.serverEpochMs()>=since)
        for(event in events.asReversed()) {
            if(event.userId==user && !event.isRead && event.createdAt.serverEpochMs()>=since)
                show(context,user,binding,event.id,event.relatedOrderId)
        }
    }
}
class OrderAlertsJob:JobService(){
    private var task:Job?=null
    override fun onStartJob(params:JobParameters):Boolean{
        JahanApi.initialize(applicationContext)
        task=CoroutineScope(Dispatchers.IO).launch{
            try{
                JahanApi.awaitInitialization()
                if (JahanApi.currentUserOrNull()!=null) {
                    OrderAlerts.configure(applicationContext,UserPreferencesStore(applicationContext).preferences.first().notificationsEnabled)
                    OrderAlerts.sync(applicationContext)
                } else if (JahanApi.awaitingApproval.value && OrderAlerts.allowed(applicationContext)
                    && UserPreferencesStore(applicationContext).preferences.first().notificationsEnabled
                    && JahanApi.checkApproval(true)=="approved" && JahanApi.awaitingApproval.value) {
                    val open=PendingIntent.getActivity(this@OrderAlertsJob,719,Intent(applicationContext,MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val alert=NotificationCompat.Builder(applicationContext,OrderAlerts.CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("جهان‌نت")
                        .setContentText("حساب شما فعال شد. برای ورود برنامه را باز کنید.")
                        .setOnlyAlertOnce(true).setAutoCancel(true).setContentIntent(open).build()
                    getSystemService(NotificationManager::class.java).notify(719,alert)
                }
                jobFinished(params,false)
            }
            catch(e:CancellationException){throw e}
            catch(_:Exception){jobFinished(params,true)}
        }
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean{task?.cancel();return true}
}
