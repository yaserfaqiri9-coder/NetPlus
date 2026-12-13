package com.example.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.example.R
import com.example.domain.model.AfghanPhoneUtils

/** IranSans FaNum maps ASCII codepoints to Persian shapes. Keep numbers visibly Latin. */
private val LatinDigitFont = FontFamily(Font(R.font.inter))
fun latinDigitText(raw: String): AnnotatedString {
    val value=AfghanPhoneUtils.toAsciiDigits(raw)
    return buildAnnotatedString {
        append(value)
        Regex("[0-9]+").findAll(value).forEach {
            addStyle(SpanStyle(fontFamily=LatinDigitFont),it.range.first,it.range.last+1)
        }
    }
}
