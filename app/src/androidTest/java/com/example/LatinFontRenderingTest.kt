package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.theme.JahanFontFamily
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pure local rendering: no repository, authentication, user data or network access. */
@RunWith(AndroidJUnit4::class)
class LatinFontRenderingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun allDigitScriptsRenderLatinAndPersianLettersRemainIdentical() {
        var weight by mutableStateOf(FontWeight.Normal)
        val original = FontFamily(
            Font(R.font.iransansx_fanum_regular, FontWeight.Normal),
            Font(R.font.iransansx_fanum_medium, FontWeight.Medium),
            Font(R.font.iransansx_fanum_bold, FontWeight.Bold)
        )
        compose.setContent {
            Column {
                val style = TextStyle(color = Color.Black, fontSize = 24.sp,
                    lineHeight = 40.sp, fontWeight = weight, textDirection = TextDirection.Ltr)
                listOf(
                    Triple("latin", "0123456789", JahanFontFamily),
                    Triple("persianDigits", "۰۱۲۳۴۵۶۷۸۹", JahanFontFamily),
                    Triple("arabicDigits", "٠١٢٣٤٥٦٧٨٩", JahanFontFamily),
                    Triple("letters", "جهان‌نت افغانستان", JahanFontFamily),
                    Triple("originalLetters", "جهان‌نت افغانستان", original),
                    Triple("originalDigits", "0123456789", original)
                ).forEach { (tag, text, family) ->
                    Text(text, Modifier.width(320.dp).height(44.dp).background(Color.White).testTag(tag),
                        style = style.copy(fontFamily = family))
                }
            }
        }
        for (nextWeight in listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.Bold)) {
            compose.runOnIdle { weight = nextWeight }
            compose.waitForIdle()
            fun bitmap(tag: String) = compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
            val latin = bitmap("latin")
            assertTrue("Persian digits must render Latin at $nextWeight", latin.sameAs(bitmap("persianDigits")))
            assertTrue("Arabic digits must render Latin at $nextWeight", latin.sameAs(bitmap("arabicDigits")))
            assertFalse("FaNum digit shapes must be replaced at $nextWeight", latin.sameAs(bitmap("originalDigits")))
            assertTrue("Persian text must retain its exact pixels at $nextWeight", bitmap("letters").sameAs(bitmap("originalLetters")))
        }
    }
}
