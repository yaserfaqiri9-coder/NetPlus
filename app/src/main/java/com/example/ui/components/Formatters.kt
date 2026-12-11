package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.R
import com.example.ui.theme.ArianaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Display-only Latin grouping for quantity labels; no price or product model is changed. */
fun formatLatinCatalogLabel(raw: String): String {
    val ascii = com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(raw)
    val match = Regex("^([0-9,]+)(\\s+(?:UC|CP|GB|MB)\\b.*)$", RegexOption.IGNORE_CASE).matchEntire(ascii) ?: return ascii
    val number = match.groupValues[1].replace(",", "").toLongOrNull() ?: return ascii
    return java.text.NumberFormat.getIntegerInstance(Locale.US).format(number) + match.groupValues[2]
}

@DrawableRes
fun drawableForImageKey(imageKey: String): Int? = when (imageKey.lowercase()) {
    "pubg", "np_pubg" -> R.drawable.ref_gamepubg
    "freefire", "np_freefire" -> R.drawable.ref_gamefree
    "cod", "np_cod" -> R.drawable.ref_gamecod
    else -> null
}

fun formatPersianDateTime(epochMs: Long): String {
    val months = listOf(
        "جنوری", "فبروری", "مارچ", "اپریل", "می", "جون",
        "جولای", "آگست", "سپتمبر", "اکتوبر", "نوامبر", "دسامبر"
    )
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }
    val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
    val month = months[cal.get(java.util.Calendar.MONTH)]
    val year = cal.get(java.util.Calendar.YEAR)
    val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
    return "$day $month $year، ${timeFmt.format(Date(epochMs))}"
}

fun formatShortTime(epochMs: Long): String {
    if (epochMs <= 0L) return "نامشخص"
    return SimpleDateFormat("HH:mm - dd/MM", Locale.US).format(Date(epochMs))
}

fun providerBrandColor(code: String): Color = when (code.uppercase()) {
    "AWCC" -> ArianaColors.OperatorAwcc
    "ROSHAN" -> ArianaColors.OperatorRoshan
    "ETISALAT" -> ArianaColors.OperatorEtisalat
    "ATOMA" -> ArianaColors.OperatorAtoma
    "SALAAM" -> ArianaColors.OperatorSalaam
    else -> ArianaColors.PrimaryBlue
}
