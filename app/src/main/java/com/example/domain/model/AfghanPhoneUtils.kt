package com.example.domain.model

import android.util.Patterns

/**
 * Normalizes Afghanistan mobile numbers to strict international E.164 format (+937XXXXXXXX)
 * and translates raw authentication/network errors into safe user-facing Dari messages.
 */
object AfghanPhoneUtils {

    private val AFGHAN_E164_REGEX = Regex("^\\+937[0-9]{8}$")

    fun toAsciiDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Normalizes inputs like:
     * - 0700123456 -> +93700123456
     * - 700123456 -> +93700123456
     * - 0093700123456 / 00930700123456 -> +93700123456
     * - +93700123456 / +930700123456 / 93700123456 -> +93700123456
     * Throws IllegalArgumentException with a Dari message if not a valid Afghan mobile number.
     */
    fun normalizeToE164(rawInput: String): String {
        return tryNormalizeToE164(rawInput)
            ?: throw IllegalArgumentException("شماره موبایل معتبر افغانستان وارد کنید (مثال: 0700123456 یا +93700123456).")
    }

    fun tryNormalizeToE164(rawInput: String): String? {
        val ascii = toAsciiDigits(rawInput).trim()
        val stripped = ascii.filterNot { it.isWhitespace() || it in "-().‎‏‐‑‒–—―" }
        if (stripped.isEmpty()) return null

        val national = when {
            stripped.startsWith("+93") -> stripped.removePrefix("+93").removePrefix("0")
            stripped.startsWith("0093") -> stripped.removePrefix("0093").removePrefix("0")
            stripped.startsWith("93") && stripped.length >= 11 -> stripped.removePrefix("93").removePrefix("0")
            stripped.startsWith("0") -> stripped.removePrefix("0")
            else -> stripped
        }

        if (!national.all { it.isDigit() }) return null
        val candidate = "+93$national"
        return candidate.takeIf { AFGHAN_E164_REGEX.matches(it) }
    }

    // ATRA allocations published in the ITU Afghanistan E.164 national numbering plan.
    fun operatorCode(input: String): String? {
        val digits = toAsciiDigits(input).filterNot { it.isWhitespace() || it in "-()." }
        val local = when {
            digits.startsWith("+93") -> "0" + digits.drop(3).removePrefix("0")
            digits.startsWith("0093") -> "0" + digits.drop(4).removePrefix("0")
            else -> digits
        }
        if (local.length !in 4..10 || !local.all { it in '0'..'9' }) return null
        return when (local.take(4)) {
            "0711" -> "AWCC"
            "0728", "0729" -> "ROSHAN"
            "0730" -> "ETISALAT"
            "0744", "0747", "0748", "0749" -> "SALAAM"
            "0764", "0765", "0766", "0767" -> "ATOMA"
            else -> when (local.take(3)) {
                "070" -> "AWCC"
                "075" -> "AFGHAN_TELECOM"
                "077" -> "ATOMA"
                "078" -> "ETISALAT"
                "079" -> "ROSHAN"
                else -> null
            }
        }
    }

    fun isValidEmail(rawInput: String): Boolean {
        val clean = rawInput.trim()
        return clean.contains("@") && Patterns.EMAIL_ADDRESS.matcher(clean).matches()
    }
}

class SmsVerificationUnavailableException(
    val normalizedPhoneE164: String,
    message: String
) : IllegalStateException(message)

object AuthErrorTranslator {

    fun isSmsUnavailableError(throwable: Throwable): Boolean {
        val raw = collectMessages(throwable).lowercase()
        return raw.contains("phone_provider_disabled") ||
            raw.contains("unsupported phone provider") ||
            raw.contains("sms_send_failed") ||
            raw.contains("sms provider") ||
            raw.contains("twilio") ||
            raw.contains("otp_disabled") ||
            raw.contains("phone logins are disabled") ||
            raw.contains("phone signups are disabled")
    }

    fun toDariMessage(throwable: Throwable, fallback: String = "خطا در احراز هویت. لطفاً دوباره تلاش کنید."): String {
        if (throwable is IllegalArgumentException || throwable is SmsVerificationUnavailableException) {
            return sanitizeIfSafe(throwable.message, fallback)
        }
        val raw = collectMessages(throwable).lowercase()
        return when {
            raw.contains("migration_read_only") -> "ثبت مالی موقتاً بسته است. با مدیر سیستم تماس بگیرید."
            raw.contains("documented opening required") -> "ابتدا افتتاحیهٔ صندوق این ارز را ثبت کنید."
            raw.contains("insufficient treasury balance") -> "موجودی قابل تخصیص صندوق کافی نیست."
            raw.contains("موجودی مشتری برای کسر کافی نیست") -> "موجودی کیف پول مشتری برای کسر کافی نیست."
            raw.contains("payment_reference_required") -> "مرجع پرداخت معتبر با حداقل سه نویسه وارد کنید."
            raw.contains("deposit_already_reviewed") -> "این درخواست قبلاً بررسی شده است."
            raw.contains("duplicate document") || raw.contains("23505") -> "این سند قبلاً ثبت شده است."
            raw.contains("request conflict") -> "مشخصات با سند قبلی مطابقت ندارد."
            raw == "authentication_rate_limit" || raw == "rate_limit" -> "تلاش بیش از حد است. چند دقیقه بعد دوباره امتحان کنید."
            raw.contains("credentials_rejected") -> "رمز فعلی درست نیست."
            raw.contains("order_network_mismatch") -> "شماره و شبکهٔ انتخاب‌شده مطابقت ندارند."
            raw.contains("payment_method_changed") ->
                "روش پرداخت تغییر کرده است. فهرست روش‌ها را تازه کنید. اگر قبلاً پول فرستاده‌اید، دوباره پرداخت نکنید و با پشتیبانی تماس بگیرید."
            raw.contains("deposit_receipt_invalid") ->
                "پیوست رسید پذیرفته نشد. تصویر رسید و فعال بودن پیوست را بررسی کنید."
            raw.contains("deposit_retry_mismatch") ->
                "درخواستی با همین شناسه ثبت شده است. تاریخچهٔ شارژ را بررسی کنید."
            raw.contains("deposit_duplicate") ->
                "این مرجع پرداخت قبلاً ثبت شده است؛ تاریخچهٔ شارژ را بررسی کنید."
            raw.contains("deposit_currency_changed") || raw.contains("currency_selection_required") ->
                "واحد پول حساب نیاز به تازه‌سازی دارد. از کیف پول دوباره وارد درخواست شارژ شوید."
            raw.contains("deposit_input_invalid") ->
                "مبلغ و شمارهٔ پیگیری پرداخت را بررسی کنید."
            isSmsUnavailableError(throwable) ->
                "تایید پیامکی در سرور فعال نیست. از گزینه «ثبت درخواست فعال‌سازی توسط مدیر» استفاده کنید."
            raw.contains("invalid_credentials") || raw.contains("invalid login credentials") ->
                "شماره موبایل یا رمز عبور نادرست است."
            raw.contains("phone_not_confirmed") || raw.contains("email_not_confirmed") ->
                "حساب شما هنوز تایید نشده است. کد تایید را وارد کنید یا منتظر تایید مدیر بمانید."
            raw.contains("user_already_exists") || raw.contains("already registered") || raw.contains("phone_exists") ->
                "این شماره موبایل قبلاً در سیستم ثبت شده است."
            raw.contains("otp_expired") || raw.contains("token has expired") || raw.contains("invalid otp") ->
                "کد تایید نادرست یا منقضی شده است."
            raw.contains("weak_password") || raw.contains("password should be at least") ->
                "رمز عبور ضعیف است. لطفاً رمز عبور قوی‌تری با حداقل ۶ کاراکتر انتخاب کنید."
            raw.contains("over_sms_send_rate_limit") || raw.contains("over_request_rate_limit") || raw.contains("rate limit") || raw.contains("429") ->
                "تعداد درخواست‌ها زیاد است. لطفاً چند دقیقه بعد دوباره امتحان کنید."
            raw.contains("email_address_invalid") ->
                "نشانی ایمیل معتبر نیست."
            raw.contains("user_banned") || raw.contains("غیرفعال") ->
                "حساب کاربری شما غیرفعال شده است. با پشتیبانی تماس بگیرید."
            raw.contains("unknownhost") || raw.contains("connectexception") || raw.contains("timeout") || raw.contains("network") || raw.contains("unreachable") ->
                "اتصال به سرور برقرار نشد. لطفاً اینترنت خود را بررسی کنید."
            else -> fallback
        }
    }

    private fun sanitizeIfSafe(message: String?, fallback: String): String {
        if (message.isNullOrBlank()) return fallback
        val lower = message.lowercase()
        val containsSensitive = lower.contains("http://") ||
            lower.contains("https://") ||
            lower.contains("supabase.co") ||
            lower.contains("apikey") ||
            lower.contains("bearer ") ||
            lower.contains("authorization") ||
            lower.contains("sb_publishable") ||
            lower.contains("eyj") ||
            lower.contains("exception") ||
            lower.contains("stacktrace")
        return if (containsSensitive) fallback else message
    }

    private fun collectMessages(t: Throwable): String {
        val sb = StringBuilder()
        var curr: Throwable? = t
        var depth = 0
        while (curr != null && depth < 5) {
            if (!curr.message.isNullOrBlank()) {
                sb.append(curr.message).append(' ')
            }
            curr = curr.cause
            depth++
        }
        return sb.toString()
    }
}

fun validPersonalPassword(value: String): Boolean =
    value.codePointCount(0, value.length) >= 6 && value.toByteArray(Charsets.UTF_8).size <= 72
