package com.example.ui

import com.example.domain.model.SmsVerificationUnavailableException

// Network exceptions can include Authorization headers, API keys or raw SQL errors.
internal fun localizedUiError(error: Throwable, fallback: String = "عملیات انجام نشد. دوباره تلاش کنید."): String {
    if (error !is IllegalArgumentException && error !is IllegalStateException &&
        error !is SmsVerificationUnavailableException) return fallback
    val message = error.message?.trim()?.takeIf { it.length in 2..220 } ?: return fallback
    if (message.any { it == '\n' || it == '\r' || Character.isISOControl(it) } ||
        !message.any { it in '\u0600'..'\u06ff' }) return fallback
    val visible = message.replace(Regex("""\b(?:AFN|USD|TOMAN|NetPlus|ArianaGame|UC|SMS)\b"""), "")
    if (visible.any { it in 'a'..'z' || it in 'A'..'Z' }) return fallback
    return message
}
