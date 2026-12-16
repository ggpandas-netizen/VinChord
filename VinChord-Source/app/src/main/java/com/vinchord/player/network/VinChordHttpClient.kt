package com.vinchord.player.network

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Shared singleton OkHttpClient for VinChord network callers (OTA updates, lyrics,
 * metadata enrichment, scrobbling, and cloud streaming) to reuse TLS sessions,
 * HTTP/2 multiplexing, and a single bounded connection pool.
 */
object VinChordHttpClient {

    const val USER_AGENT: String = "VinChord-Android"

    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(6, 3, TimeUnit.MINUTES))
            .addInterceptor { chain ->
                val req = chain.request()
                val next = if (req.header("User-Agent") == null) {
                    req.newBuilder().header("User-Agent", USER_AGENT).build()
                } else {
                    req
                }
                chain.proceed(next)
            }
            .build()
    }

    /**
     * Returns a lightweight derived client sharing the exact same dispatcher and
     * connection pool while overriding per-call timeouts (e.g., large APK downloads).
     */
    fun withTimeouts(connectSeconds: Long, readSeconds: Long): OkHttpClient =
        shared.newBuilder()
            .connectTimeout(connectSeconds.coerceAtLeast(1L), TimeUnit.SECONDS)
            .readTimeout(readSeconds.coerceAtLeast(1L), TimeUnit.SECONDS)
            .build()

    data class TextResponse(
        val code: Int,
        val body: String
    ) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    @Throws(IOException::class)
    fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient = shared
    ): TextResponse {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            return TextResponse(
                code = resp.code,
                body = resp.body?.string().orEmpty()
            )
        }
    }

    @Throws(IOException::class)
    fun post(
        url: String,
        body: RequestBody,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient = shared
    ): TextResponse {
        val builder = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            return TextResponse(
                code = resp.code,
                body = resp.body?.string().orEmpty()
            )
        }
    }
}
