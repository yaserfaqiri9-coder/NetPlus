package com.example.ui.screens
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.theme.ArianaTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V12AdminVisualTest {
@get:Rule val compose=createComposeRule()
private fun capture(width:Int){
 val user=com.example.domain.model.UserProfile("admin-test","مدیر","","",com.example.domain.model.UserRole.ADMIN,com.example.domain.model.Currency.AFN,true,createdAtEpochMs=0)
 val state=com.example.ui.ArianaAppUiState(authState=com.example.ui.AuthUiState.Authenticated(user),isOnline=false)
 var page by androidx.compose.runtime.mutableStateOf(0)
 var view:View?=null
 compose.setContent{view=LocalView.current;ArianaTheme{when(page){0->AdminDashboardScreen(state,{}, {}, {}, {}, {}, {}, {}, {});1->AdminUsersScreen(state,{},{});else->AdminReportsScreen(state,{})}}}
 for(i in 0..2){compose.runOnIdle{page=i};compose.waitForIdle()
 compose.runOnIdle{val v=requireNotNull(view).rootView;val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b));check(b.width==width);val dest=File("build/v13-visual/admin-"+i+"-"+width+".png");dest.parentFile.mkdirs();dest.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)};b.recycle()}}
}
@Test @Config(sdk=[34],qualifiers="w320dp-h844dp-mdpi") fun guest320()=capture(320)
@Test @Config(sdk=[34],qualifiers="w360dp-h844dp-mdpi") fun guest360()=capture(360)
@Test @Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi") fun guest390()=capture(390)
@Test @Config(sdk=[34],qualifiers="w412dp-h844dp-mdpi") fun guest412()=capture(412)
@Test @Config(sdk=[34],qualifiers="w480dp-h844dp-mdpi") fun guest480()=capture(480)
}
