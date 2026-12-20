package com.example.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.domain.model.*
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReferencePurchaseSheet
import com.example.ui.theme.ArianaTheme
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogCompactTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val network=TelecomProvider("a","ROSHAN","Roshan","روشن",0x112233,true)
    private val game=GameService("svc_jn_sms","cat","پیامک","","","","",ServiceType.DIGITAL_SERVICE,false,false,true)

    private fun tap(tag:String){
        val button=rule.onNodeWithTag(tag).assertIsDisplayed().assertIsEnabled()
        val bounds=button.fetchSemanticsNode().boundsInWindow
        val root=button.fetchSemanticsNode().layoutInfo
        check(bounds.height >= root.height - 1 && bounds.width >= root.width - 1) { "Clipped action: $tag" }
        button.performTouchInput { click() }
        rule.waitForIdle()
    }
    private fun keyboard(tag:String){
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
        if (InstrumentationRegistry.getArguments().getString("captureKeyboard")=="true") {
            android.os.SystemClock.sleep(2200)
            val instrument=InstrumentationRegistry.getInstrumentation()
            val image=requireNotNull(instrument.uiAutomation.takeScreenshot())
            val file=java.io.File(instrument.targetContext.getExternalFilesDir(null),"$tag.png")
            file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
            image.recycle()
        }
    }
    @Before fun staging(){check(InstrumentationRegistry.getInstrumentation().targetContext.packageName.endsWith(".staging"))}

    @Test fun packageWithKeyboard(){
        var saved:ProductPackage?=null
        val draft=ProductPackage("",game.id,null,"پیامک آزمایشی","","PACKAGES","10","روزانه","",0,0,0,false,1)
        rule.setContent { ArianaTheme {
            CatalogProductEditor(draft,listOf(game),listOf(network),true,{},{saved=it},guided=true)
        } }
        rule.onNodeWithTag("catalog_product_provider").performScrollTo().performClick()
        rule.onNodeWithTag("catalog_product_provider_option_a").performClick()
        keyboard("catalog_product_validity")
        tap("catalog_editor_save")
        keyboard("catalog_price_toman")
        tap("catalog_editor_save")
        rule.onNodeWithTag("catalog_product_active").performScrollTo().assertIsOff()
        tap("catalog_editor_save")
        rule.runOnIdle { check(requireNotNull(saved).let { it.providerId=="a" && !it.isActive }) }
    }
    @Test fun serviceWithKeyboard(){
        var saved=false
        val categories=listOf(ServiceCategory("cat","other","خدمات",CategoryType.OTHER,1,true))
        rule.setContent { ArianaTheme { CatalogServiceEditor(game,categories,true,{},{saved=true}) } }
        keyboard("catalog_service_name")
        tap("catalog_editor_save")
        rule.runOnIdle { check(saved) }
    }
    @Test fun purchaseWithKeyboard(){
        var clicks=0
        rule.setContent { ArianaTheme {
            ReferencePurchaseSheet("بررسی سفارش",{},actions={
                PrimaryButton("ثبت سفارش",{clicks++},Modifier.weight(1f),testTag="submit_order")
                Button(onClick={},modifier=Modifier.weight(.72f).heightIn(min=48.dp)) {Text("انصراف")}
            }) {
                repeat(12){ Text("بسته آزمایشی") }
                OutlinedTextField("نمونه",{},Modifier.testTag("note"))
            }
        } }
        keyboard("note")
        tap("submit_order")
        rule.runOnIdle { check(clicks==1) }
    }
}
