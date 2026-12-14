package com.liliwatch.tv.data.catalog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class AnimeSamaHttpClient internal constructor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
    private val minimumRequestIntervalMs: Long = MINIMUM_REQUEST_INTERVAL_MS,
    internal val domainConfig: AnimeSamaDomainConfig = AnimeSamaDomainConfig(),
) {
    init {
        require(minimumRequestIntervalMs >= 0L)
    }

    private val mutex = Mutex()
    private val lastRequestAt = AtomicLong(0L)

    suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("User-Agent", "LiliWatch/0.1 (prototype Android TV)")
                .build()

            executeWithRetry(request)
        }
    }

    suspend fun postForm(url: String, fields: Map<String, String>): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val form = FormBody.Builder().apply {
                fields.forEach { (key, value) -> add(key, value) }
            }.build()
            val request = Request.Builder()
                .url(url)
                .post(form)
                .header("Accept", "text/html,*/*")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Origin", domainConfig.baseUrl)
                .header("Referer", "${domainConfig.baseUrl}/")
                .header("User-Agent", "LiliWatch/0.1 (prototype Android TV)")
                .build()

            executeWithRetry(request)
        }
    }

    private suspend fun executeWithRetry(request: Request): String {
        var attempt = 0
        while (true) {
            awaitRateLimit()
            val response = try {
                execute(request)
            } catch (failure: java.io.IOException) {
                if (attempt++ == 0) {
                    LOGGER.warning("Connection failed; retrying once (${failure.javaClass.simpleName})")
                    continue
                }
                LOGGER.severe("Request failed after retry (${failure.javaClass.simpleName})")
                throw failure
            }

            if (!response.isSuccessful) {
                if (attempt == 0 && response.code.isRetryableAnimeSamaStatus()) {
                    val retryAfterMs = response.retryAfterDelayMillis()
                    if (retryAfterMs == null || retryAfterMs <= MAX_RETRY_AFTER_MS) {
                        LOGGER.warning("HTTP ${response.code}; retrying once")
                        response.close()
                        attempt++
                        if (retryAfterMs != null && retryAfterMs > 0L) delay(retryAfterMs)
                        continue
                    }
                }
                val statusCode = response.code
                response.close()
                LOGGER.warning("Request failed with HTTP $statusCode")
                throw AnimeSamaHttpException(statusCode)
            }

            val body = try {
                response.use { it.body?.string() }
            } catch (failure: java.io.IOException) {
                if (attempt++ == 0) {
                    LOGGER.warning("Response read failed; retrying once (${failure.javaClass.simpleName})")
                    continue
                }
                LOGGER.severe("Response read failed after retry (${failure.javaClass.simpleName})")
                throw failure
            }
            if (!body.isNullOrBlank()) {
                return body
            }

            if (attempt++ == 0) {
                LOGGER.warning("Empty response; retrying once")
                continue
            }
            throw java.io.IOException("Anime-Sama returned an empty response.")
        }
    }

    private suspend fun awaitRateLimit() {
        val remaining = minimumRequestIntervalMs - (System.currentTimeMillis() - lastRequestAt.get())
        if (remaining > 0L) delay(remaining)
        lastRequestAt.set(System.currentTimeMillis())
    }

    private fun Response.retryAfterDelayMillis(): Long? =
        header("Retry-After")?.let(::parseRetryAfterMillis)

    private companion object {
        const val MINIMUM_REQUEST_INTERVAL_MS = 3_000L
        const val MAX_RETRY_AFTER_MS = 30_000L
        val LOGGER = java.util.logging.Logger.getLogger("AnimeSamaHttp")
    }

    private suspend fun execute(request: Request): Response =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: java.io.IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        continuation.resume(response) { _, cancelledResponse, _ ->
                            cancelledResponse.close()
                        }
                    }
                },
            )
        }
}

internal fun Int.isRetryableAnimeSamaStatus(): Boolean =
    this == 408 || this == 429 || this in 500..599

internal fun parseRetryAfterMillis(
    value: String,
    nowMillis: Long = System.currentTimeMillis(),
): Long? {
    value.trim().toLongOrNull()?.let { seconds ->
        if (seconds >= 0L) return seconds.coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L
    }
    val normalized = value.trim()
    val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
        isLenient = false
        timeZone = TimeZone.getTimeZone("GMT")
    }
    val position = ParsePosition(0)
    val retryAt = parser.parse(normalized, position) ?: return null
    if (position.index != normalized.length) return null
    return (retryAt.time - nowMillis).coerceAtLeast(0L)
}

internal class AnimeSamaHttpException(val statusCode: Int) :
    java.io.IOException("Anime-Sama returned HTTP $statusCode.")
