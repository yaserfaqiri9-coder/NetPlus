package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.repository.*
import com.example.ui.ArianaAppUiState
import com.example.ui.AuthUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal val LocalBusinessPages=staticCompositionLocalOf<BusinessPages?> { null }

internal class BusinessWindow<T>(val active: Boolean, initial: List<T>) {
    var rows by mutableStateOf(initial)
    var next by mutableStateOf<BusinessCursor?>(null)
    var loading by mutableStateOf(active)
    var error by mutableStateOf<String?>(null)
    var revision by mutableIntStateOf(0)
    private val trail=mutableListOf<BusinessCursor?>(null)
    val cursor get()=trail.last()
    var loadedCursor: BusinessCursor? = null
    val page get()=trail.lastIndex
    fun forward(){if(!loading&&next!=null){trail.add(next);revision++}}
    fun previous(){if(!loading&&trail.size>1){trail.removeAt(trail.lastIndex);revision++}}
    fun refresh(){if(!loading)revision++}
}

/** Account, connectivity and filters own the window. Cancel old work before displaying a new query. */
@Composable
internal fun <T> rememberBusinessWindow(
    state: ArianaAppUiState, key: Any, fallback: List<T>,
    load: suspend (BusinessPages,BusinessCursor?)->BusinessPage<T>
): BusinessWindow<T> {
    val source=LocalBusinessPages.current
    val user=(state.authState as? AuthUiState.Authenticated)?.user?.id
    if(source==null)return remember(user,key,fallback) { BusinessWindow(false,fallback) }
    val window=remember(user,state.isOnline,key,source) { BusinessWindow<T>(true,emptyList()) }
    val currentLoad by rememberUpdatedState(load)
    val changes by source.changes.collectAsState()
    LaunchedEffect(window,window.revision,changes,state.actionInProgress,state.actionMessage) {
        if(state.actionInProgress)return@LaunchedEffect
        window.loading=true;window.error=null
        if(window.cursor!=window.loadedCursor) { window.rows=emptyList();window.next=null }
        try {
            val filters=(key as? Pair<*,*>)?.second as? Map<*,*>
            if(window.page==0 && !filters?.get("q")?.toString().isNullOrBlank()) delay(180)
            val page=currentLoad(source,window.cursor)
            window.rows=page.rows;window.next=page.next;window.loadedCursor=window.cursor
        }catch(e:CancellationException){throw e}
        catch(_:Exception){window.rows=emptyList();window.next=null;window.error=if(state.isOnline)"دریافت این صفحه تأیید نشد؛ دوباره تلاش کنید." else "این صفحه در حافظهٔ دستگاه موجود نیست."}
        finally{window.loading=false}
    }
    return window
}

@Composable internal fun BusinessPageControls(window: BusinessWindow<*>) {
    if(!window.active)return
    Column(Modifier.fillMaxWidth()) {
        if(window.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        window.error?.let { Text(it,color=MaterialTheme.colorScheme.error);TextButton(onClick=window::refresh){Text("تلاش دوباره")} }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(enabled=!window.loading&&window.page>0,onClick=window::previous){Text("قبلی")}
            Text("صفحه "+(window.page+1),Modifier.padding(top=12.dp))
            TextButton(enabled=!window.loading&&window.next!=null,onClick=window::forward){Text("بعدی")}
        }
    }
}
