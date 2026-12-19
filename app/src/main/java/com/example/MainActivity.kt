package com.example

import android.os.Bundle
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.imePadding
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.ArianaDatabase
import com.example.data.local.UserPreferencesStore
import com.example.data.remote.JahanConfig
import com.example.data.remote.GoogleSignInRedirect
import com.example.data.remote.JahanRemoteDataSource
import com.example.data.repository.ArianaRepository
import com.example.data.repository.NetworkMonitor
import com.example.ui.ArianaViewModel
import com.example.ui.navigation.ArianaAppRoot
import com.example.ui.theme.ArianaTheme

class MainActivity : ComponentActivity() {
    private lateinit var arianaViewModel: ArianaViewModel

    private fun openAlert(value:android.content.Intent?){
        val user=value?.getStringExtra("account")?:return
        val order=value.getStringExtra("order")?:return
        if(OrderAlerts.validTap(this,value) && (order.isEmpty() || runCatching{java.util.UUID.fromString(order)}.isSuccess)) OrderAlerts.destination.value=user to order
    }
    override fun onNewIntent(intent:android.content.Intent){
        super.onNewIntent(intent);openAlert(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState==null)openAlert(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )

        val appContext = applicationContext
        com.example.data.remote.JahanApi.initialize(appContext)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val db = ArianaDatabase.getInstance(appContext)
                val prefs = UserPreferencesStore(appContext)
                val networkMonitor = NetworkMonitor(appContext)
                val remote = JahanRemoteDataSource()
                val repository = ArianaRepository(
                    context = appContext,
                    dao = db.arianaDao(),
                    prefs = prefs,
                    networkMonitor = networkMonitor,
                    remote = remote
                )
                return ArianaViewModel(repository) as T
            }
        }

        arianaViewModel = ViewModelProvider(this, factory)[ArianaViewModel::class.java]
        setContent {
            ArianaTheme {
                val vm = arianaViewModel
                val owner = LocalLifecycleOwner.current
                LaunchedEffect(owner, vm) {
                    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        launch { OrderAlerts.listen(appContext) }
                        var cycle = 0
                        while (true) {
                            val arrivals = vm.refreshForegroundData(includeCatalog = cycle++ % 4 == 0)
                            if (arrivals > 0) {
                                Toast.makeText(appContext, "سفارش تازه: $arrivals", Toast.LENGTH_SHORT).show()
                            }
                            runCatching { OrderAlerts.sync(appContext) }
                            delay(30_000)
                        }
                    }
                }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.imePadding()) { ArianaAppRoot(viewModel = vm) }
            }
        }
    }
}
