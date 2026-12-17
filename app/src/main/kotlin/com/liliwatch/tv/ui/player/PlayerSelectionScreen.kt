package com.liliwatch.tv.ui.player

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.data.catalog.AnimeSamaHttpException
import com.liliwatch.tv.data.catalog.AnimeSamaPlaybackException
import com.liliwatch.tv.data.catalog.AnimeSamaPlaybackTarget
import com.liliwatch.tv.data.catalog.AnimeSamaReader
import com.liliwatch.tv.ui.components.LiliLoadingIndicator
import com.liliwatch.tv.ui.components.TvScreenHeader
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliError
import com.liliwatch.tv.ui.theme.LiliFocusBorder
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliSurfaceElevated
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import java.io.IOException
import java.net.URI
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

private enum class ReaderAction {
    PLAY,
    INSPECT,
}

internal data class ReaderDomainInfo(
    val kind: String,
    val host: String,
)

internal fun readerDomainInfo(target: AnimeSamaPlaybackTarget): ReaderDomainInfo? {
    val host = runCatching { URI(target.url).host?.lowercase(Locale.ROOT) }
        .getOrNull()
        ?.takeIf(String::isNotBlank)
        ?: return null
    val kind = when (target) {
        is AnimeSamaPlaybackTarget.Media -> "Flux vidéo"
        is AnimeSamaPlaybackTarget.ReaderPage -> "Lecteur web"
    }
    return ReaderDomainInfo(kind, host)
}

private sealed interface ReaderLoadState {
    data object Loading : ReaderLoadState
    data object Empty : ReaderLoadState
    data class Available(val readers: List<AnimeSamaReader>) : ReaderLoadState
    data class Failed(val message: String) : ReaderLoadState
}

@Composable
fun PlayerSelectionScreen(
    animeTitle: String,
    seasonTitle: String,
    episodeTitle: String,
    sourceKey: String,
    loadReaders: suspend () -> List<AnimeSamaReader>,
    resolveReader: suspend (AnimeSamaReader) -> AnimeSamaPlaybackTarget,
    onPlay: (AnimeSamaPlaybackTarget) -> Unit,
    onChooseLocalVideo: () -> Unit,
    localPlaybackError: String?,
    onBack: () -> Unit,
) {
    var reloadAttempt by remember(sourceKey) { mutableIntStateOf(0) }
    var loadState by remember(sourceKey) { mutableStateOf<ReaderLoadState>(ReaderLoadState.Loading) }
    var resolvingReaderId by remember(sourceKey) { mutableStateOf<String?>(null) }
    var resolvingReaderAction by remember(sourceKey) { mutableStateOf<ReaderAction?>(null) }
    var failedReaderId by remember(sourceKey) { mutableStateOf<String?>(null) }
    var failedReaderAction by remember(sourceKey) { mutableStateOf<ReaderAction?>(null) }
    var resolveError by remember(sourceKey) { mutableStateOf<String?>(null) }
    var resolvedTargets by remember(sourceKey) {
        mutableStateOf<Map<String, AnimeSamaPlaybackTarget>>(emptyMap())
    }
    var expandedReaderId by remember(sourceKey) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val currentLoadReaders by rememberUpdatedState(loadReaders)
    val currentResolveReader by rememberUpdatedState(resolveReader)
    val currentOnPlay by rememberUpdatedState(onPlay)

    LaunchedEffect(sourceKey, reloadAttempt) {
        loadState = ReaderLoadState.Loading
        resolvingReaderId = null
        resolvingReaderAction = null
        failedReaderId = null
        failedReaderAction = null
        resolveError = null
        resolvedTargets = emptyMap()
        expandedReaderId = null
        loadState = try {
            currentLoadReaders().let { readers ->
                if (readers.isEmpty()) ReaderLoadState.Empty else ReaderLoadState.Available(readers)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logPlaybackFailure("reader-list", failure)
            ReaderLoadState.Failed(playbackErrorMessage(failure))
        }
    }

    fun resolveReader(reader: AnimeSamaReader, action: ReaderAction) {
        if (resolvingReaderId != null) return
        scope.launch {
            resolvingReaderId = reader.id
            resolvingReaderAction = action
            failedReaderId = null
            failedReaderAction = null
            resolveError = null
            try {
                val target = resolvedTargets[reader.id] ?: currentResolveReader(reader)
                if (action == ReaderAction.INSPECT) {
                    resolvedTargets = resolvedTargets + (reader.id to target)
                    expandedReaderId = reader.id
                } else {
                    resolvedTargets = resolvedTargets - reader.id
                    currentOnPlay(target)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                logPlaybackFailure("reader-resolve", failure)
                failedReaderId = reader.id
                failedReaderAction = action
                resolveError = playbackErrorMessage(failure)
            } finally {
                resolvingReaderId = null
                resolvingReaderAction = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LiliBackground)
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        TvScreenHeader(
            title = "Choix du lecteur",
            subtitle = "$animeTitle · $seasonTitle · $episodeTitle",
            onBack = onBack,
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Lecteurs disponibles",
            style = MaterialTheme.typography.titleLarge,
            color = LiliTextPrimary,
        )
        Spacer(modifier = Modifier.height(12.dp))

        when (val state = loadState) {
            ReaderLoadState.Loading -> LiliLoadingIndicator(
                label = "Recherche des lecteurs Anime-Sama…",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            ReaderLoadState.Empty -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Aucun lecteur disponible pour cet épisode.",
                    style = MaterialTheme.typography.titleMedium,
                    color = LiliTextSecondary,
                )
                Text(
                    text = "Tu peux réessayer ou choisir une vidéo locale.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LiliTextSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { reloadAttempt++ },
                    colors = ButtonDefaults.colors(
                        containerColor = LiliSurfaceElevated,
                        contentColor = LiliTextPrimary,
                        focusedContainerColor = LiliPrimary,
                        focusedContentColor = LiliBackground,
                    ),
                ) {
                    Text("Réessayer")
                }
            }

            is ReaderLoadState.Failed -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = LiliError,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { reloadAttempt++ },
                    colors = ButtonDefaults.colors(
                        containerColor = LiliSurfaceElevated,
                        contentColor = LiliTextPrimary,
                        focusedContainerColor = LiliPrimary,
                        focusedContentColor = LiliBackground,
                    ),
                ) {
                    Text("Réessayer")
                }
            }

            is ReaderLoadState.Available -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${state.readers.size} source${if (state.readers.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                )
                state.readers.forEach { reader ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { resolveReader(reader, ReaderAction.PLAY) },
                                enabled = resolvingReaderId == null,
                                modifier = Modifier.weight(1f),
                                shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                                colors = ButtonDefaults.colors(
                                    containerColor = LiliSurfaceElevated,
                                    contentColor = LiliTextPrimary,
                                    focusedContainerColor = LiliPrimary,
                                    focusedContentColor = LiliBackground,
                                    disabledContainerColor = LiliSurfaceElevated,
                                    disabledContentColor = LiliTextSecondary,
                                ),
                                border = ButtonDefaults.border(
                                    focusedBorder = Border(
                                        border = BorderStroke(2.dp, LiliFocusBorder),
                                        shape = RoundedCornerShape(10.dp),
                                    ),
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = reader.label,
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        reader.language?.let { language ->
                                            Text(
                                                text = language,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (resolvingReaderId == reader.id &&
                                            resolvingReaderAction == ReaderAction.PLAY
                                        ) {
                                            "Connexion…"
                                        } else {
                                            "OK · Lancer"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    if (expandedReaderId == reader.id) {
                                        expandedReaderId = null
                                    } else if (resolvedTargets.containsKey(reader.id)) {
                                        expandedReaderId = reader.id
                                    } else {
                                        resolveReader(reader, ReaderAction.INSPECT)
                                    }
                                },
                                enabled = resolvingReaderId == null,
                                shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                                colors = ButtonDefaults.colors(
                                    containerColor = LiliSurfaceElevated,
                                    contentColor = LiliTextPrimary,
                                    focusedContainerColor = LiliPrimary,
                                    focusedContentColor = LiliBackground,
                                    disabledContainerColor = LiliSurfaceElevated,
                                    disabledContentColor = LiliTextSecondary,
                                ),
                                border = ButtonDefaults.border(
                                    focusedBorder = Border(
                                        border = BorderStroke(2.dp, LiliFocusBorder),
                                        shape = RoundedCornerShape(10.dp),
                                    ),
                                ),
                            ) {
                                Text(
                                    text = if (resolvingReaderId == reader.id &&
                                        resolvingReaderAction == ReaderAction.INSPECT
                                    ) {
                                        "Recherche…"
                                    } else if (expandedReaderId == reader.id) {
                                        "Masquer"
                                    } else {
                                        "Infos"
                                    },
                                )
                            }
                        }
                        if (expandedReaderId == reader.id) {
                            val info = resolvedTargets[reader.id]?.let(::readerDomainInfo)
                            Text(
                                text = info?.let { "${it.kind} · ${it.host}" }
                                    ?: "Domaine indisponible pour cette source.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LiliTextSecondary,
                                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
                resolveError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LiliError,
                    )
                    Button(
                        onClick = {
                            state.readers.firstOrNull { it.id == failedReaderId }
                                ?.let { reader ->
                                    resolveReader(reader, failedReaderAction ?: ReaderAction.PLAY)
                                }
                        },
                        enabled = resolvingReaderId == null,
                    ) {
                        Text(
                            if (failedReaderAction == ReaderAction.INSPECT) {
                                "Réessayer les infos"
                            } else {
                                "Réessayer le lecteur"
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onChooseLocalVideo,
            modifier = Modifier.fillMaxWidth(),
            shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
            colors = ButtonDefaults.colors(
                containerColor = LiliSurfaceElevated,
                contentColor = LiliTextPrimary,
                focusedContainerColor = LiliPrimary,
                focusedContentColor = LiliBackground,
            ),
        ) {
            Text("Choisir une vidéo locale")
        }
        localPlaybackError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = LiliError,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun playbackErrorMessage(failure: Exception): String = when (failure) {
    is AnimeSamaPlaybackException.InvalidInput ->
        "Les informations du lecteur sont invalides."
    is AnimeSamaPlaybackException.ParseFailure ->
        "La réponse du lecteur n’a pas pu être interprétée."
    is AnimeSamaPlaybackException.UnsupportedSource ->
        "Ce lecteur ne fournit pas de source lisible."
    is AnimeSamaHttpException -> when {
        failure.statusCode == 429 -> "Anime-Sama demande d’attendre avant de réessayer."
        failure.statusCode >= 500 -> "Le lecteur Anime-Sama est temporairement indisponible."
        else -> "Le lecteur a répondu avec une erreur HTTP ${failure.statusCode}."
    }
    is SocketTimeoutException -> "Le délai de réponse du lecteur a expiré."
    is UnknownHostException -> "Le serveur du lecteur est introuvable."
    is IOException -> "Connexion au lecteur impossible."
    else -> "Impossible de charger ce lecteur."
}

private fun logPlaybackFailure(stage: String, failure: Exception) {
    val causes = generateSequence(failure as Throwable?) { it.cause }
        .take(4)
        .joinToString(" -> ") { it.javaClass.simpleName }
    val frames = failure.stackTrace.take(24)
        .joinToString(" <- ") {
            "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
        }
    Log.w("AnimeSamaPlayback", "$stage failed ($causes) at $frames")
}
