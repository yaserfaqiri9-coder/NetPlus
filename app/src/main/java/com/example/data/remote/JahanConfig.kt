package com.example.data.remote

import com.example.BuildConfig
import java.net.URI

/** Public API origin only. No publishable key, database password, or provider secret in the APK. */
object JahanConfig {
    val url get() = BuildConfig.API_URL.trim()
    val googleCustomerSignIn get() = isConfigured && BuildConfig.GOOGLE_CUSTOMER_SIGN_IN == "true"
    val googleCallbackScheme get() = "${BuildConfig.APPLICATION_ID}.auth"
    val googleCallbackUrl get() = "$googleCallbackScheme://oauth/callback"
    val assistanceSubmitUrl: String? get() = null
    val isConfigured get() = runCatching { URI(url) }.getOrNull()?.let {
        it.scheme == "https" && (if (BuildConfig.APPLICATION_ID.endsWith(".staging"))
            it.host == "localhost" && it.port == 18443
        else !BuildConfig.DEBUG && it.host == "netplus.novatechsoft.com" && it.port in listOf(-1,443)) && it.userInfo == null &&
            it.query == null && it.fragment == null && it.path in listOf("", "/")
    } == true
    val client: JahanApi? get() {
        check(!BuildConfig.APPLICATION_ID.endsWith(".staging") || isConfigured) { "نشانی سرور آزمایشی معتبر نیست." }
        return JahanApi.takeIf { isConfigured }
    }
}
