package com.yuzaas.iptvplayer.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

object Http {
    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 10; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) IPTVPlayer/1.0"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    /** Opens a GET request. The caller must close the response. */
    fun open(url: String, userAgent: String): Response {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent.ifBlank { DEFAULT_UA })
            .build()
        val resp = client.newCall(req).execute()
        if (!resp.isSuccessful) {
            val code = resp.code
            resp.close()
            com.yuzaas.iptvplayer.AppLog.w("HTTP", "$code ${resp.message} for ${com.yuzaas.iptvplayer.AppLog.mask(url)}")
            throw IOException("HTTP $code")
        }
        return resp
    }

    fun getString(url: String, userAgent: String): String =
        open(url, userAgent).use { it.body?.string() ?: "" }
}
