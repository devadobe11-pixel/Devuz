package com.lagradost.cloudstream3.network

import com.lagradost.nicehttp.getHeaders
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Response
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

class CloudflareKiller : Interceptor {
    companion object {
        const val TAG = "CloudflareKiller"
        val global: CloudflareKiller by lazy { CloudflareKiller() }

        fun parseCookieMap(cookie: String): Map<String, String> =
            cookie.split(";").associate {
                val split = it.split("=")
                (split.getOrNull(0)?.trim() ?: "") to (split.getOrNull(1)?.trim() ?: "")
            }.filter { it.key.isNotBlank() && it.value.isNotBlank() }
    }

    val savedCookies: MutableMap<String, Map<String, String>> = ConcurrentHashMap()

    fun getCookieHeaders(url: String): Headers {
        val ua = WebViewResolver.webViewUserAgent?.let { mapOf("user-agent" to it) } ?: emptyMap()
        return getHeaders(ua, null, savedCookies[URI(url).host] ?: emptyMap())
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val cookies = savedCookies[request.url.host] ?: return chain.proceed(request)
        val merged = (request.header("Cookie")?.let(::parseCookieMap) ?: emptyMap()) + cookies
        val ua = WebViewResolver.webViewUserAgent?.let { mapOf("user-agent" to it) } ?: emptyMap()
        return chain.proceed(request.newBuilder().headers(getHeaders(request.headers.toMap() + ua, null, merged)).build())
    }
}
