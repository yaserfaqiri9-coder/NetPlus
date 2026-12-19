package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ArianaTheme
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w600dp-h1100dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AfghanReferenceRenderTest {
    @get:Rule val compose=createComposeRule()

    @Test fun renderReferenceAndResponsiveSizes(){
        var width by mutableIntStateOf(580)
        var id by mutableIntStateOf(2039)
        lateinit var view:View
        var left=0;var top=0;var actualWidth=0;var height=0
        compose.setContent{
            view=LocalView.current
            ArianaTheme{
                Box(Modifier.size(width.dp,(if(width==580)953 else 844).dp).onGloballyPositioned {
                    val xy=it.positionInRoot();left=xy.x.roundToInt();top=xy.y.roundToInt()
                    actualWidth=it.size.width;height=it.size.height
                }) { key(width,id){ReferenceScenario(id)} }
            }
        }
        for(w in listOf(580,360,393,480)){
            compose.runOnIdle{width=w}
            for(n in 2039..2066){
                compose.runOnIdle{id=n};compose.waitForIdle()
                if(w==580) {
                    val entries=JSONArray()
                    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),useUnmergedTree=true)
                        .fetchSemanticsNodes().forEach { node ->
                            val layout=mutableListOf<TextLayoutResult>()
                            if(node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layout)==true){
                                layout.forEach { line ->
                                    val r=node.boundsInRoot
                                    val style=line.layoutInput.style
                                    entries.put(JSONObject().put("text",line.layoutInput.text.text)
                                        .put("xywh",JSONArray(listOf(r.left-left,r.top-top,r.width,r.height)))
                                        .put("font_sp",style.fontSize.value.toDouble()).put("weight",style.fontWeight?.weight?:400)
                                        .put("baselines",JSONArray((0 until line.lineCount).map{r.top-top+line.getLineBaseline(it)})))
                                }
                            }
                        }
                    val file=File("build/afghan-reference/580/"+n+"-text.json")
                    file.parentFile?.mkdirs()
                    file.writeText(entries.toString(2))
                }
                compose.runOnIdle{
                    assertEquals(w,actualWidth)
                    assertEquals(if(w==580)953 else 844,height)
                    val bitmap=Bitmap.createBitmap(actualWidth,height,Bitmap.Config.ARGB_8888)
                    val canvas=Canvas(bitmap)
                    canvas.translate(-left.toFloat(),-top.toFloat())
                    view.draw(canvas)
                    val file=File("build/afghan-reference/"+w+"/"+n+".png")
                    file.parentFile?.mkdirs()
                    file.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                    bitmap.recycle()
                }
            }
        }
    }

    @Test fun browseOperatorAndGuestPrompt(){
        compose.setContent{ArianaTheme{ReferenceScenario(2043)}}
        compose.onNodeWithText("بسته انترنت افغانستان").performScrollTo().performClick()
        compose.onNodeWithText("مشاهده محصولات").performClick()
        compose.onNodeWithText("اینترنت").performClick()
        compose.onNodeWithText("تایید خرید").performClick()
        compose.onNodeWithText("4 جی بی انترنت هفته وار 🌍").performClick()
        compose.onNodeWithText("بازگشت به فروشگاه").performClick()
        compose.onAllNodesWithText("قیمت فروش").onFirst().assertExists()
    }

    @Test fun walletAndCustomerPicker(){
        compose.setContent{ArianaTheme{ReferenceScenario(2064)}}
        compose.onNodeWithText("کیف پول").performClick()
        compose.onNodeWithText("تبدیل موجودی").performClick()
        compose.onNodeWithText("ارز مقصد").assertExists()
        compose.onNodeWithContentDescription("خانه").performClick()
        compose.onNodeWithText("برداشت").performClick()
        compose.onNodeWithContentDescription("جستجوی مشتری").performClick()
        compose.onNodeWithText("موردی یافت نشد").assertExists()
    }
}

