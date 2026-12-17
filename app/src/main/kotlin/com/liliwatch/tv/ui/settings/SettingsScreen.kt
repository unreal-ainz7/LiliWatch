package com.liliwatch.tv.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.data.settings.TmdbApiConfigurationState
import com.liliwatch.tv.data.settings.TmdbApiKeySaveResult
import com.liliwatch.tv.data.settings.TmdbApiKeyValidation
import com.liliwatch.tv.ui.components.RailDestination
import com.liliwatch.tv.ui.components.TvNavigationRail
import com.liliwatch.tv.ui.components.TvScreenHeader
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliError
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliPrimaryContainer
import com.liliwatch.tv.ui.theme.LiliSecondary
import com.liliwatch.tv.ui.theme.LiliSubtleBorder
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliSurfaceVariant
import com.liliwatch.tv.ui.theme.LiliTextMuted
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onOpenHome: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCatalog: () -> Unit = {},
    onBack: () -> Unit,
    tmdbConfiguration: TmdbApiConfigurationState,
    onTestTmdbApiKey: suspend (String) -> TmdbApiKeyValidation,
    onSaveTmdbApiKey: suspend (String) -> TmdbApiKeySaveResult,
    onClearTmdbApiKey: suspend () -> Boolean,
) {
    val scope = rememberCoroutineScope()
    var apiKeyDraft by remember { mutableStateOf("") }
    var isKeyVisible by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf<SettingsMessage?>(null) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(LiliBackground),
    ) {
        TvNavigationRail(
            selected = RailDestination.SETTINGS,
            onSelectHome = onOpenHome,
            onSelectSearch = onOpenSearch,
            onSelectSettings = {},
            onSelectCatalog = onOpenCatalog,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LiliBackground)
                .padding(horizontal = 36.dp, vertical = 28.dp),
        ) {
            TvScreenHeader(
                title = "Réglages",
                subtitle = "Configuration des API et état des modules",
                onBack = onBack,
            )

            Spacer(modifier = Modifier.height(22.dp))

            androidx.compose.foundation.lazy.LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "tmdb-configuration") {
                    TmdbConfigurationCard(
                        configuration = tmdbConfiguration,
                        apiKeyDraft = apiKeyDraft,
                        onApiKeyDraftChanged = {
                            apiKeyDraft = it
                            actionMessage = null
                        },
                        isKeyVisible = isKeyVisible,
                        onToggleKeyVisibility = { isKeyVisible = !isKeyVisible },
                        isWorking = isWorking,
                        actionMessage = actionMessage,
                        onTest = {
                            scope.launch {
                                isWorking = true
                                try {
                                    val validation = onTestTmdbApiKey(apiKeyDraft)
                                    actionMessage = SettingsMessage(
                                        text = validation.displayMessage(),
                                        success = validation == TmdbApiKeyValidation.Valid,
                                    )
                                } finally {
                                    isWorking = false
                                }
                            }
                        },
                        onSave = {
                            scope.launch {
                                isWorking = true
                                try {
                                    when (val result = onSaveTmdbApiKey(apiKeyDraft)) {
                                        TmdbApiKeySaveResult.Saved -> {
                                            apiKeyDraft = ""
                                            actionMessage = SettingsMessage(
                                                text = "Clé validée et enregistrée de manière chiffrée.",
                                                success = true,
                                            )
                                        }
                                        is TmdbApiKeySaveResult.Rejected -> {
                                            actionMessage = SettingsMessage(
                                                text = result.validation.displayMessage(),
                                                success = false,
                                            )
                                        }
                                        TmdbApiKeySaveResult.StorageUnavailable -> {
                                            actionMessage = SettingsMessage(
                                                text = "Le stockage sécurisé est indisponible; la clé n’a pas été enregistrée.",
                                                success = false,
                                            )
                                        }
                                    }
                                } finally {
                                    isWorking = false
                                }
                            }
                        },
                        onClear = {
                            scope.launch {
                                isWorking = true
                                try {
                                    actionMessage = if (onClearTmdbApiKey()) {
                                        apiKeyDraft = ""
                                        SettingsMessage(
                                            text = "Clé supprimée de cet appareil.",
                                            success = true,
                                        )
                                    } else {
                                        SettingsMessage(
                                            text = "Le stockage sécurisé est indisponible; la clé n’a pas été modifiée.",
                                            success = false,
                                        )
                                    }
                                } finally {
                                    isWorking = false
                                }
                            }
                        },
                    )
                }

                item(key = "module-status") {
                    ModuleStatusCard()
                }
            }
        }
    }
}

@Composable
private fun TmdbConfigurationCard(
    configuration: TmdbApiConfigurationState,
    apiKeyDraft: String,
    onApiKeyDraftChanged: (String) -> Unit,
    isKeyVisible: Boolean,
    onToggleKeyVisibility: () -> Unit,
    isWorking: Boolean,
    actionMessage: SettingsMessage?,
    onTest: () -> Unit,
    onSave: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LiliSurface)
            .padding(horizontal = 24.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Configuration des API  /  TMDB",
                    style = MaterialTheme.typography.titleLarge,
                    color = LiliTextPrimary,
                )
                Text(
                    text = "Optionnel : ajoute ta clé API v3 pour enrichir les métadonnées et la découverte. Kitsu fonctionne sans clé TMDB.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                )
            }

            when {
                !configuration.isLoaded -> Text(
                    text = "Chargement du stockage sécurisé…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextMuted,
                )
                configuration.storageUnavailable -> Text(
                    text = "Le stockage sécurisé est indisponible. TMDB reste désactivé.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliError,
                )
                configuration.hasKey -> Text(
                    text = "Clé enregistrée de manière chiffrée sur cet appareil.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliSecondary,
                )
                else -> Text(
                    text = "Aucune clé configurée. LiliWatch continue avec Kitsu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextMuted,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = LiliSubtleBorder,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicTextField(
                    value = apiKeyDraft,
                    onValueChange = onApiKeyDraftChanged,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 14.dp),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = LiliTextPrimary),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done,
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                    ),
                    visualTransformation = if (isKeyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    decorationBox = { innerTextField ->
                    Box {
                            if (apiKeyDraft.isEmpty()) {
                                Text(
                                    text = "Colle ta clé API TMDB",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = LiliTextMuted,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Button(
                    onClick = onToggleKeyVisibility,
                    enabled = !isWorking,
                    colors = ButtonDefaults.colors(
                        containerColor = LiliSurfaceVariant,
                        contentColor = LiliTextPrimary,
                        focusedContainerColor = LiliPrimaryContainer,
                        focusedContentColor = LiliTextPrimary,
                    ),
                ) {
                    Text(if (isKeyVisible) "Masquer" else "Afficher")
                }
            }

            Text(
                text = "Crée une clé dans les paramètres API de TMDB. La clé n’est jamais incluse dans l’APK ni affichée après enregistrement.",
                style = MaterialTheme.typography.bodySmall,
                color = LiliTextSecondary,
            )
            Text(
                text = "www.themoviedb.org/settings/api  ·  developer.themoviedb.org/docs/getting-started",
                style = MaterialTheme.typography.bodySmall,
                color = LiliPrimary,
            )
            Text(
                text = "Ce produit utilise l’API TMDB, mais n’est ni approuvé ni certifié par TMDB.",
                style = MaterialTheme.typography.bodySmall,
                color = LiliTextMuted,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onTest,
                    enabled = !isWorking && apiKeyDraft.isNotBlank(),
                    colors = ButtonDefaults.colors(
                        containerColor = LiliSurfaceVariant,
                        contentColor = LiliTextPrimary,
                        focusedContainerColor = LiliPrimaryContainer,
                        focusedContentColor = LiliTextPrimary,
                    ),
                ) {
                    Text("Tester la clé")
                }
                Button(
                    onClick = onSave,
                    enabled = !isWorking && apiKeyDraft.isNotBlank() && !configuration.storageUnavailable,
                    colors = ButtonDefaults.colors(
                        containerColor = LiliPrimary,
                        contentColor = Color(0xFF001D33),
                        focusedContainerColor = LiliSecondary,
                        focusedContentColor = Color(0xFF002023),
                    ),
                ) {
                    Text("Enregistrer")
                }
                Button(
                    onClick = onClear,
                    enabled = !isWorking && configuration.hasKey && !configuration.storageUnavailable,
                    colors = ButtonDefaults.colors(
                        containerColor = LiliSurfaceVariant,
                        contentColor = LiliTextPrimary,
                        focusedContainerColor = LiliPrimaryContainer,
                        focusedContentColor = LiliTextPrimary,
                    ),
                ) {
                    Text("Supprimer la clé")
                }
            }

            actionMessage?.let { message ->
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.success) LiliSecondary else LiliError,
                )
            }
        }
}

@Composable
private fun ModuleStatusCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LiliSurfaceVariant)
            .border(
                BorderStroke(1.dp, LiliSubtleBorder.copy(alpha = 0.6f)),
                RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text("État des modules", style = MaterialTheme.typography.titleMedium, color = LiliTextPrimary)
        Text("Kitsu · métadonnées publiques, sans clé", style = MaterialTheme.typography.bodyMedium, color = LiliTextSecondary)
        Text(
            "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            style = MaterialTheme.typography.bodySmall,
            color = LiliTextMuted,
        )
    }
}

private data class SettingsMessage(val text: String, val success: Boolean)

private fun TmdbApiKeyValidation.displayMessage(): String = when (this) {
    TmdbApiKeyValidation.Valid -> "La clé TMDB est valide."
    TmdbApiKeyValidation.Empty -> "Saisis une clé API avant de continuer."
    TmdbApiKeyValidation.InvalidKey -> "Clé refusée par TMDB. Vérifie-la puis réessaie."
    TmdbApiKeyValidation.RateLimited -> "TMDB limite les requêtes. Attends un peu avant de réessayer."
    TmdbApiKeyValidation.NetworkFailure -> "TMDB est injoignable. Vérifie la connexion réseau."
    TmdbApiKeyValidation.ServiceUnavailable -> "Le service TMDB est temporairement indisponible."
    is TmdbApiKeyValidation.HttpFailure -> "TMDB a répondu avec une erreur HTTP $statusCode."
}
