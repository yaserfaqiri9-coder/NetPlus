package com.example.ui.screens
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
class V12GuestVisualTest {
@get:Rule val compose=createComposeRule()
private fun capture(width:Int){
 var view:View?=null
 compose.setContent{view=LocalView.current;ArianaTheme{GuestStore(load={"""[{"kind":"service","id":"pubg","title":"پابجی موبایل","description":"","service_id":"pubg"},{"kind":"product","id":"test","service_id":"pubg","title":"بستهٔ بررسی چینش","price_afn":63,"price_usd_minor":95,"price_toman":10000}]"""},login={})}}
 compose.waitForIdle()
 compose.onNodeWithText("خدمات فروشگاه").assertExists()
 compose.runOnIdle{val v=requireNotNull(view).rootView;val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888);v.draw(Canvas(b));check(b.width==width);val dest=File("build/v13-visual/guest-"+width+".png");dest.parentFile.mkdirs();dest.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)};b.recycle()}
}
@Test @Config(sdk=[34],qualifiers="w320dp-h844dp-mdpi") fun guest320()=capture(320)
@Test @Config(sdk=[34],qualifiers="w360dp-h844dp-mdpi") fun guest360()=capture(360)
@Test @Config(sdk=[34],qualifiers="w390dp-h844dp-mdpi") fun guest390()=capture(390)
@Test @Config(sdk=[34],qualifiers="w412dp-h844dp-mdpi") fun guest412()=capture(412)
@Test @Config(sdk=[34],qualifiers="w480dp-h844dp-mdpi") fun guest480()=capture(480)
}
