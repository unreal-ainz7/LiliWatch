package com.liliwatch.tv.data.search

import com.liliwatch.tv.data.catalog.AnimeSamaHttpException
import com.liliwatch.tv.data.metadata.KitsuHttpException
import kotlinx.serialization.SerializationException
import java.io.InterruptedIOException
import java.net.UnknownHostException

enum class AnimeSearchFailureKind {
    NETWORK,
    TIMEOUT,
    HTTP,
    PARSING,
}

data class AnimeSearchFailure(
    val kind: AnimeSearchFailureKind,
    val message: String,
    val httpStatus: Int? = null,
)

internal fun Throwable.toAnimeSamaSearchFailure(): AnimeSearchFailure = when (this) {
    is AnimeSamaHttpException -> AnimeSearchFailure(
        kind = AnimeSearchFailureKind.HTTP,
        message = when {
            statusCode == 429 -> "Anime-Sama limite les requêtes. Réessaie dans un instant."
            statusCode >= 500 -> "Anime-Sama est temporairement indisponible."
            else -> "Anime-Sama a refusé la requête."
        },
        httpStatus = statusCode,
    )
    is InterruptedIOException -> AnimeSearchFailure(
        AnimeSearchFailureKind.TIMEOUT,
        "Anime-Sama met trop de temps à répondre.",
    )
    is UnknownHostException -> AnimeSearchFailure(
        AnimeSearchFailureKind.NETWORK,
        "Anime-Sama est introuvable sur le réseau.",
    )
    is SerializationException -> AnimeSearchFailure(
        AnimeSearchFailureKind.PARSING,
        "La réponse d’Anime-Sama n’a pas pu être lue.",
    )
    else -> AnimeSearchFailure(
        AnimeSearchFailureKind.NETWORK,
        "Connexion à Anime-Sama impossible.",
    )
}

internal fun Throwable.toKitsuSearchFailure(): AnimeSearchFailure {
    if (this is KitsuHttpException) {
        return AnimeSearchFailure(
            kind = AnimeSearchFailureKind.HTTP,
            message = when {
                statusCode == 429 -> "Kitsu limite les requêtes. Réessaie dans un instant."
                statusCode >= 500 -> "Kitsu est temporairement indisponible."
                else -> "Kitsu a refusé la requête."
            },
            httpStatus = statusCode,
        )
    }
    val kind = when (this) {
        is InterruptedIOException -> AnimeSearchFailureKind.TIMEOUT
        is SerializationException -> AnimeSearchFailureKind.PARSING
        else -> AnimeSearchFailureKind.NETWORK
    }
    return AnimeSearchFailure(
        kind = kind,
        message = when (kind) {
            AnimeSearchFailureKind.TIMEOUT -> "Kitsu met trop de temps à répondre."
            AnimeSearchFailureKind.PARSING -> "La réponse de Kitsu n’a pas pu être lue."
            else -> "Kitsu est indisponible sur le réseau."
        },
    )
}
