package com.liliwatch.tv.data.catalog

import java.io.IOException
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.test.runTest

class AnimeSamaHttpClientTest {
    @Test
    fun retriesOneTransientHttpFailure() = runTest {
        val requests = AtomicInteger()
        val client = AnimeSamaHttpClient(
            client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val attempt = requests.incrementAndGet()
                    response(chain, if (attempt == 1) 503 else 200, "ok")
                }
                .build(),
            minimumRequestIntervalMs = 0L,
        )

        assertEquals("ok", client.get("https://anime-sama.tv/test"))
        assertEquals(2, requests.get())
    }

    @Test
    fun retriesOneEmptySuccessfulResponse() = runTest {
        val requests = AtomicInteger()
        val client = AnimeSamaHttpClient(
            client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val attempt = requests.incrementAndGet()
                    response(chain, 200, if (attempt == 1) "" else "ok")
                }
                .build(),
            minimumRequestIntervalMs = 0L,
        )

        assertEquals("ok", client.get("https://anime-sama.tv/test"))
        assertEquals(2, requests.get())
    }

    @Test
    fun doesNotRetryPermanentHttpFailure() = runTest {
        val requests = AtomicInteger()
        val client = AnimeSamaHttpClient(
            client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    requests.incrementAndGet()
                    response(chain, 404, "not found")
                }
                .build(),
            minimumRequestIntervalMs = 0L,
        )

        var statusCode: Int? = null
        try {
            client.get("https://anime-sama.tv/test")
        } catch (failure: AnimeSamaHttpException) {
            statusCode = failure.statusCode
        }
        assertEquals(404, statusCode)
        assertEquals(1, requests.get())
    }

    @Test
    fun retriesOneIoFailure() = runTest {
        val requests = AtomicInteger()
        val client = AnimeSamaHttpClient(
            client = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    if (requests.incrementAndGet() == 1) throw IOException("temporary failure")
                    response(chain, 200, "ok")
                })
                .build(),
            minimumRequestIntervalMs = 0L,
        )

        assertEquals("ok", client.get("https://anime-sama.tv/test"))
        assertEquals(2, requests.get())
    }

    @Test
    fun parsesRetryAfterAsSecondsOrHttpDate() {
        val retryTime = Instant.parse("2025-01-01T00:00:10Z")
        val header = DateTimeFormatter.RFC_1123_DATE_TIME.format(retryTime.atZone(ZoneOffset.UTC))

        assertEquals(2_000L, parseRetryAfterMillis("2", nowMillis = 0L))
        assertEquals(10_000L, parseRetryAfterMillis(header, nowMillis = retryTime.minusSeconds(10).toEpochMilli()))
        assertTrue(429.isRetryableAnimeSamaStatus())
        assertTrue(503.isRetryableAnimeSamaStatus())
        assertFalse(404.isRetryableAnimeSamaStatus())
    }

    private fun response(
        chain: Interceptor.Chain,
        statusCode: Int,
        body: String,
    ): Response = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(statusCode)
        .message(if (statusCode == 200) "OK" else "Failure")
        .body(body.toResponseBody())
        .build()
}
