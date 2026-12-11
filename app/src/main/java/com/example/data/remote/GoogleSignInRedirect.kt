package com.example.data.remote

import android.net.Uri

internal sealed interface GoogleSignInRedirect {
    class Success(val code: String) : GoogleSignInRedirect
    data object Cancelled : GoogleSignInRedirect

    companion object {
        private val codeFormat = Regex("[A-Za-z0-9_-]{16,256}")
        fun parse(raw: String?, expectedScheme: String): GoogleSignInRedirect? {
            val uri = raw?.let(Uri::parse) ?: return null
            if (!uri.isHierarchical || uri.scheme != expectedScheme || uri.encodedAuthority != "oauth" ||
                uri.encodedPath != "/callback" || uri.encodedFragment != null) return null
            val codes = uri.getQueryParameters("code")
            if (codes.isEmpty() && uri.getQueryParameters("error").size == 1) return Cancelled
            val code = codes.singleOrNull()?.takeIf(codeFormat::matches) ?: return null
            return if (uri.queryParameterNames == setOf("code")) Success(code) else null
        }
    }
}
