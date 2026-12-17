package com.liliwatch.tv.data.settings

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class HttpTmdbApiKeyValidatorTest {
    @Test
    fun distinguishesInvalidKeyRateLimitAndServiceFailure() = runBlocking {
        assertEquals(
            TmdbApiKeyValidation.InvalidKey,
            validatorWithResponse(401).validate("test-key"),
        )
        assertEquals(
            TmdbApiKeyValidation.RateLimited,
            validatorWithResponse(429).validate("test-key"),
        )
        assertEquals(
            TmdbApiKeyValidation.ServiceUnavailable,
            validatorWithResponse(503).validate("test-key"),
        )
    }

    @Test
    fun reportsNetworkFailureAndRejectsAnEmptyKeyWithoutRequest() = runBlocking {
        val networkFailure = HttpTmdbApiKeyValidator(
            client = OkHttpClient.Builder()
                .addInterceptor { throw IOException("offline") }
                .build(),
        )

        assertEquals(TmdbApiKeyValidation.Empty, networkFailure.validate("  "))
        assertEquals(TmdbApiKeyValidation.NetworkFailure, networkFailure.validate("test-key"))
    }

    private fun validatorWithResponse(statusCode: Int) = HttpTmdbApiKeyValidator(
        client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCode)
                    .message("test")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build(),
    )
}
