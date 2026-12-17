package com.liliwatch.tv.data.settings

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

class HttpTmdbApiKeyValidator(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build(),
) : TmdbApiKeyValidator {
    override suspend fun validate(apiKey: String): TmdbApiKeyValidation {
        val candidate = apiKey.trim()
        if (candidate.isEmpty()) return TmdbApiKeyValidation.Empty

        val url = "$TMDB_API_ROOT/configuration".toHttpUrl()
            .newBuilder()
            .addQueryParameter("api_key", candidate)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "LiliWatch/0.1")
            .build()

        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) {
                            continuation.resume(TmdbApiKeyValidation.NetworkFailure)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val result = response.use {
                            when {
                                it.isSuccessful -> TmdbApiKeyValidation.Valid
                                it.code == 401 || it.code == 403 -> TmdbApiKeyValidation.InvalidKey
                                it.code == 429 -> TmdbApiKeyValidation.RateLimited
                                it.code >= 500 -> TmdbApiKeyValidation.ServiceUnavailable
                                else -> TmdbApiKeyValidation.HttpFailure(it.code)
                            }
                        }
                        if (continuation.isActive) continuation.resume(result)
                    }
                },
            )
        }
    }

    private companion object {
        const val TMDB_API_ROOT = "https://api.themoviedb.org/3"
    }
}
