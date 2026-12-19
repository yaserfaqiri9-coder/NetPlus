package com.example

import android.app.NotificationManager
import android.media.AudioAttributes
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.remote.JahanApi
import com.example.data.remote.JahanConfig
import io.ktor.http.HttpMethod
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assume.assumeTrue
import java.io.File

/** Optional disposable test, never connects to a configured production origin. */
class JahanNotificationLabTest {
    @Test fun stageSession() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(ctx.packageName.endsWith(".staging") && JahanConfig.url=="https://localhost:18443")
        val file=File(ctx.filesDir,"ephemeral-lab-input")
        assumeTrue(file.isFile)
        val item=JSONObject(file.readText())
        check(file.delete())
        runBlocking(Dispatchers.IO) {
            JahanApi.initialize(ctx)
            JahanApi.awaitInitialization()
            val owner=JahanApi.signIn(item.getString("phone"),item.getString("password"))
            check(owner==item.getString("owner"))
            OrderAlerts.configure(ctx,true)
            val manager=ctx.getSystemService(NotificationManager::class.java)
            val channel=manager.getNotificationChannel(OrderAlerts.CHANNEL)
            check(OrderAlerts.allowed(ctx) && channel.importance==NotificationManager.IMPORTANCE_HIGH)
            check(channel.audioAttributes.usage==AudioAttributes.USAGE_NOTIFICATION && channel.sound!=null)
        }
    }

    @Test fun endStageSession() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(ctx.packageName.endsWith(".staging") && JahanConfig.url=="https://localhost:18443")
        assumeTrue(InstrumentationRegistry.getArguments().getString("endLab")=="yes")
        runBlocking(Dispatchers.IO) {
            JahanApi.initialize(ctx)
            JahanApi.awaitInitialization()
            JahanApi.signOut()
            check(JahanApi.currentSessionOrNull()==null)
            check(ctx.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
        }
    }

    @Test fun stagingRegistration() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(ctx.packageName.endsWith(".staging") && JahanConfig.url=="https://localhost:18443")
        assumeTrue(InstrumentationRegistry.getArguments().getString("realFirebase")=="yes")
        val app=checkNotNull(com.google.firebase.FirebaseApp.initializeApp(ctx))
        check(app.options.applicationId=="1:696740191280:android:15a40a7dbb9c62e5f821f5")
        val fcm=com.google.firebase.messaging.FirebaseMessaging.getInstance()
        try {
            com.google.android.gms.tasks.Tasks.await(fcm.register(),45,java.util.concurrent.TimeUnit.SECONDS)
        } catch (e:Exception) {
            val safe = setOf("SERVICE_NOT_AVAILABLE","MISSING_INSTANCEID_SERVICE","INSTANCE_ID_RESET",
                "AUTHENTICATION_FAILED","FIS_AUTH_ERROR","INVALID_PARAMETERS","INVALID_SENDER","PHONE_REGISTRATION_ERROR",
                "TOO_MANY_REGISTRATIONS","NETWORK_ERROR","INTERNAL_SERVER_ERROR","SERVICE_NOT_SUPPORTED",
                "UNAVAILABLE","BAD_CONFIG","GMSCORE_NOT_AVAILABLE","SENDER_ID_MISMATCH","API_NOT_AVAILABLE")
            val codes=generateSequence<Throwable>(e) { it.cause }.take(8).map { cause ->
                cause.javaClass.simpleName+" "+safe.filter { cause.message.orEmpty().contains(it) }.joinToString()
            }.joinToString(" > ")
            val state=generateSequence<Throwable>(e) { it.cause }
                .filterIsInstance<com.google.firebase.installations.FirebaseInstallationsException>().firstOrNull()?.status
            val access=runCatching {
                val url=java.net.URL("https://firebaseinstallations.googleapis.com/")
                val http=url.openConnection() as javax.net.ssl.HttpsURLConnection
                http.connectTimeout=6000; http.readTimeout=6000; http.instanceFollowRedirects=false
                try { http.responseCode.toString() } finally { http.disconnect() }
            }.getOrElse { it.javaClass.simpleName }
            throw AssertionError("Registration failed $codes status=$state endpoint=$access")
        }
    }

    @Test fun panelAndOrder() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(ctx.packageName.endsWith(".staging") && JahanConfig.url=="https://localhost:18443")
        val file=File(ctx.filesDir,"ephemeral-lab-input")
        assumeTrue(file.isFile)
        val fixture=JSONObject(file.readText())
        check(file.delete())
        val nm=ctx.getSystemService(NotificationManager::class.java)
        runBlocking(Dispatchers.IO) {
            val options=checkNotNull(com.google.firebase.FirebaseApp.initializeApp(ctx)).options
            check(options.applicationId=="1:696740191280:android:15a40a7dbb9c62e5f821f5")
            JahanApi.initialize(ctx)
            JahanApi.awaitInitialization()
            val owner=JahanApi.signIn(fixture.getString("phone"),fixture.getString("password"))
            try {
                OrderAlerts.configure(ctx,true)
                check(OrderAlerts.allowed(ctx))
                val ch=nm.getNotificationChannel(OrderAlerts.CHANNEL)
                check(ch.importance==NotificationManager.IMPORTANCE_HIGH && ch.sound!=null)
                check(ch.audioAttributes.usage==AudioAttributes.USAGE_NOTIFICATION)
                val p=ctx.getSharedPreferences("order_alerts",0)
                val binding=checkNotNull(p.getString("binding",null))
                val listener=launch { OrderAlerts.listen(ctx) }
                suspend fun signal(stage:String) {
                    JahanApi.request(HttpMethod.Post,"/api/device-proof/"+stage)
                }
                try {
                    delay(800)
                    signal("ready")
                    for (step in listOf("manager","order")) {
                        val record=withTimeout(60000) {
                            while(nm.activeNotifications.isEmpty())delay(100)
                            nm.activeNotifications.single()
                        }
                        check(record.notification.channelId==OrderAlerts.CHANNEL)
                        check(record.notification.contentIntent!=null)
                        check(record.notification.visibility==android.app.Notification.VISIBILITY_PRIVATE)
                        val stamp=record.postTime
                        signal("observed"+step+"-"+stamp)
                        val received=JahanApi.select("notifications",mapOf("user_id" to owner,"is_read" to "false"))
                        val rows=org.json.JSONArray(received.data)
                        val item=(0 until rows.length()).map { rows.getJSONObject(it) }.single { it.getString("id")==record.tag }
                        check(item.getString("id")==record.tag)
                        check(item.isNull("related_order_id")==(step=="manager"))
                        OrderAlerts.sync(ctx)
                        OrderAlerts.receive(ctx,mapOf("binding" to binding, "event" to record.tag))
                        OrderAlerts.show(ctx,owner,"unbound",java.util.UUID.randomUUID().toString(),null)
                        check(nm.activeNotifications.single().postTime==stamp)
                        if(step!="order")nm.cancel(record.tag,record.id)
                        if(step=="order") {
                            val instrumentation=InstrumentationRegistry.getInstrumentation()
                            val monitor=instrumentation.addMonitor(MainActivity::class.java.name,null,false)
                            try {
                                // Let System UI perform the user gesture. Direct background launches are restricted.
                                val automation=instrumentation.uiAutomation
                                automation.executeShellCommand("cmd statusbar expand-notifications").close()
                                var clicked=false
                                withTimeout(12000) {
                                    while(!clicked) {
                                        var node=automation.rootInActiveWindow?.findAccessibilityNodeInfosByText("پیام تازه دارید")?.firstOrNull()
                                        while(node!=null && !node.isClickable)node=node.parent
                                        clicked=node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)==true
                                        delay(300)
                                    }
                                }
                                val opened=checkNotNull(instrumentation.waitForMonitorWithTimeout(monitor,15000))
                                check(OrderAlerts.validTap(ctx,opened.intent))
                                check(opened.intent.getStringExtra("account")==owner)
                                check(opened.intent.getStringExtra("order")==item.getString("related_order_id"))
                                instrumentation.runOnMainSync { opened.finish() }
                                signal("tap")
                            } finally { instrumentation.removeMonitor(monitor) }
                        }
                        delay(450)
                        OrderAlerts.sync(ctx)
                        check(nm.activeNotifications.isEmpty())
                        signal(step+"-"+stamp)
                    }
                } finally { listener.cancelAndJoin() }
            } finally { JahanApi.signOut() }
            check(nm.activeNotifications.isEmpty())
            check(ctx.getSharedPreferences("order_alerts",0).getString("binding",null)==null)
        }
    }
}
