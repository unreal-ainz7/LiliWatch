package com.liliwatch.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliSecondary
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary

@Composable
fun AnimeSamaConnectionScreen(
    isConnecting: Boolean,
    currentDomain: String,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    onContinueWithCurrentDomain: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LiliBackground)
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(LiliSurface)
                .padding(horizontal = 40.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(LiliPrimary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = LiliBackground,
                    modifier = Modifier.size(32.dp),
                )
            }
            Text(
                text = "LiliWatch",
                style = MaterialTheme.typography.titleLarge,
                color = LiliTextPrimary,
            )
            if (isConnecting) {
                LiliLoadingIndicator(
                    label = "Connexion au serveur…",
                    tint = LiliSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    text = "Vérification de l’adresse officielle Anime-Sama",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                )
            } else {
                Text(
                    text = errorMessage ?: "Impossible de vérifier l’adresse actuelle.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LiliTextPrimary,
                )
                Text(
                    text = "Adresse configurée : $currentDomain",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiliTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    onRetry?.let { retry ->
                        Button(
                            onClick = retry,
                            shape = ButtonDefaults.shape(shape = CircleShape),
                            colors = ButtonDefaults.colors(
                                containerColor = LiliPrimary,
                                contentColor = LiliBackground,
                            ),
                        ) {
                            Text("Réessayer")
                        }
                    }
                    onContinueWithCurrentDomain?.let { continueWithCurrent ->
                        Button(
                            onClick = continueWithCurrent,
                            shape = ButtonDefaults.shape(shape = CircleShape),
                            colors = ButtonDefaults.colors(
                                containerColor = LiliSurface,
                                contentColor = LiliTextPrimary,
                                focusedContainerColor = LiliSecondary,
                                focusedContentColor = LiliBackground,
                            ),
                        ) {
                            Text("Continuer")
                        }
                    }
                }
            }
        }
    }
}
