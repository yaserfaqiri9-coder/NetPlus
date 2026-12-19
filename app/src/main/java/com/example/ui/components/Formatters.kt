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
fun drawableForImageKey(imageKey: String): Int? = serviceIllustration("", imageKey)

@DrawableRes
fun serviceIllustration(title: String, key: String = "", market: String = ""): Int? {
    val label = (title + " " + key).lowercase(Locale.ROOT).replace("‌", "").replace(" ", "")
        .replace("ي", "ی").replace("ك", "ک")
    fun has(vararg hints: String) = hints.any { it in label }
    return when {
        has("پابجی","pubg") -> R.drawable.jn_pubg
        has("freefire","فریفایر") -> R.drawable.jn_freefire
        key.lowercase() in setOf("np_cod","cod") || has("کالاف","کالآف","callofduty") -> R.drawable.jn_cod
        has("ایمو","imo") -> R.drawable.jn_imo
        has("لایکی","likee") -> R.drawable.jn_likee
        has("تیکتاک","tiktok") -> R.drawable.jn_tiktok
        has("سکههپی", "happy") -> R.drawable.jn_happy
        has("پریمیوم","premium") -> R.drawable.jn_premium
        has("استار","stars","تلگرام","telegram") -> R.drawable.jn_stars
        has("وایفای","wifi","wi-fi") -> R.drawable.jn_wifi
        has("تماسرایگان", "تماسهایرایگان", "مکالمهرایگان", "freecall", "free_call") -> R.drawable.jn_free_call
        has("تماسبینالمللی", "تماسهایبینالمللی", "مکالمهبینالمللی", "internationalcall", "global_call") -> R.drawable.jn_global_call
        has("بینالمللی","international", "svc_jn_intl") -> R.drawable.jn_international
        market == "sms" || has("پیامک","sms") -> R.drawable.jn_sms
        market == "voice" || has("مکالمه","تماس","voice") -> R.drawable.jn_voice
        has("گیفت","هدیه","gift") -> R.drawable.jn_gift
        has("اجتماعی","social") -> R.drawable.jn_social
        has("ابزار","tools") -> R.drawable.jn_tools
        market == "internet" || has("اینترنت","انترنت","internet") -> R.drawable.jn_internet
        market == "recharge" || has("شارژموبایل","کردیتمبایل","recharge") -> R.drawable.jn_recharge
        has("سکههایبازی","game_topup","gamecoin") -> R.drawable.jn_games
        has("دیجیتالی","digital") -> R.drawable.jn_digital
        else -> null
    }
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
