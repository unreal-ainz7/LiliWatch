package com.liliwatch.tv.data.catalog

import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

class AnimeSamaDomainConfig(
    initialBaseUrl: String = DEFAULT_BASE_URL,
) {
    @Volatile
    private var currentBaseUrl: String =
        normalizeAnimeSamaBaseUrl(initialBaseUrl) ?: DEFAULT_BASE_URL

    val baseUrl: String
        get() = currentBaseUrl

    fun update(baseUrl: String) {
        currentBaseUrl = normalizeAnimeSamaBaseUrl(baseUrl)
            ?: throw IllegalArgumentException("Untrusted Anime-Sama base URL.")
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://anime-sama.tv"
        const val DOMAIN_RELAY_URL = "https://anime-sama.pw/"
        const val PREFERENCE_KEY = "anime_sama_base_url"
    }
}

class AnimeSamaDomainResolver internal constructor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) {
    fun resolve(): String {
        val request = Request.Builder()
            .url(AnimeSamaDomainConfig.DOMAIN_RELAY_URL)
            .header("Accept", "text/html")
            .header("User-Agent", "LiliWatch/0.1 (Android TV)")
            .build()

        val html = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Anime-Sama domain resolver returned HTTP ${response.code}.")
            }
            response.body?.string()
                ?: throw IOException("Anime-Sama domain resolver returned an empty page.")
        }
        val document = Jsoup.parse(html, AnimeSamaDomainConfig.DOMAIN_RELAY_URL)
        val publishedDestination = document.select("a[href]")
            .firstNotNullOfOrNull { link ->
                val label = link.text().trim().lowercase()
                if (!label.contains("accéder à anime-sama")) return@firstNotNullOfOrNull null
                normalizeAnimeSamaBaseUrl(link.absUrl("href"))
            }
            ?: throw IOException("No verified Anime-Sama destination was published.")

        val destinationRequest = Request.Builder()
            .url("$publishedDestination/")
            .header("Accept", "text/html")
            .header("User-Agent", "LiliWatch/0.1 (Android TV)")
            .build()
        return client.newCall(destinationRequest).execute().use { response ->
            val destinationPage = response.body?.string().orEmpty()
            animeSamaTransferDestination(destinationPage)
                ?: animeSamaBaseUrlFromUrl(response.request.url.toString())
                ?: publishedDestination
        }
    }
}

private fun animeSamaTransferDestination(html: String): String? {
    val pageText = Jsoup.parse(html).text()
    val domain = Regex(
        """(?i)(?:transfert vers|déménage sur)\s+(?:https?://)?(?:www\.)?(anime-sama\.[a-z]{2,})""",
    ).find(pageText)?.groupValues?.get(1) ?: return null
    return normalizeAnimeSamaBaseUrl("https://$domain")
}

internal fun normalizeAnimeSamaBaseUrl(value: String): String? {
    val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (uri.scheme != "https" ||
        uri.userInfo != null ||
        uri.port !in setOf(-1, 443) ||
        uri.path !in setOf("", "/") ||
        uri.query != null ||
        uri.fragment != null ||
        !isAnimeSamaDomainHost(host) ||
        host.removePrefix("www.") in knownFakeAnimeSamaHosts
    ) {
        return null
    }
    return "https://$host"
}

internal fun isAnimeSamaDomainHost(host: String): Boolean {
    val normalizedHost = host.lowercase()
    val bareHost = normalizedHost.removePrefix("www.")
    return Regex("""^anime-sama\.[a-z]{2,}$""").matches(bareHost) &&
        normalizedHost.removePrefix("www.") != "anime-sama.pw"
}

internal fun isAllowedAnimeSamaHost(host: String?, baseUrl: String): Boolean {
    val normalizedHost = host?.lowercase() ?: return false
    val baseHost = runCatching { URI(baseUrl).host?.lowercase() }.getOrNull()
        ?.removePrefix("www.")
        ?: return false
    return normalizedHost == baseHost ||
        normalizedHost == "www.$baseHost" ||
        normalizedHost == "anime-sama.tv" ||
        normalizedHost == "www.anime-sama.tv"
}

internal fun animeSamaBaseUrlFromUrl(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    val scheme = uri.scheme ?: return null
    val port = if (uri.port == -1) "" else ":${uri.port}"
    return normalizeAnimeSamaBaseUrl("$scheme://$host$port")
}

private val knownFakeAnimeSamaHosts = setOf(
    "anime-sama.at",
    "anime-sama.com.ro",
    "anime-sama.store",
    "anime-sama.com",
    "anime-sama.vip",
    "anime-sama.net",
    "anime-sama.org.uk",
    "anime-sama1.com",
    "anime-sama-fr.xyz",
    "animesama.at",
    "animesama.li",
    "animesama.ba",
    "animesama.club",
    "animesama.beauty",
    "animes-sama.fr",
    "sama-anime.biz",
)
