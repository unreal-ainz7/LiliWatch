package com.liliwatch.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.liliwatch.tv.ui.components.TvScreenHeader
import com.liliwatch.tv.ui.theme.LiliBackground
import com.liliwatch.tv.ui.theme.LiliError
import com.liliwatch.tv.ui.theme.LiliSubtleBorder
import com.liliwatch.tv.ui.theme.LiliSurface
import com.liliwatch.tv.ui.theme.LiliPrimary
import com.liliwatch.tv.ui.theme.LiliTextPrimary
import com.liliwatch.tv.ui.theme.LiliTextSecondary

@Composable
fun PlayerSelectionScreen(
    animeTitle: String,
    seasonTitle: String,
    episodeTitle: String,
    onBack: () -> Unit,
    onChooseLocalVideo: () -> Unit,
    localPlaybackError: String?,
) {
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

        Spacer(modifier = Modifier.height(22.dp))

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LiliSurface)
                    .border(1.dp, LiliSubtleBorder, RoundedCornerShape(16.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = animeTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = LiliTextPrimary,
                )
                Text(
                    text = "$seasonTitle · $episodeTitle",
                    style = MaterialTheme.typography.titleMedium,
                    color = LiliTextSecondary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LiliSurface)
                    .border(1.dp, LiliSubtleBorder, RoundedCornerShape(16.dp))
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Lecture en ligne non configurée",
                    style = MaterialTheme.typography.titleLarge,
                    color = LiliError,
                )
                Text(
                    text = "Aucun fournisseur en ligne autorisé n’est connecté. Vous pouvez lire " +
                        "une vidéo locale que vous avez le droit d’utiliser.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = LiliTextSecondary,
                )
                Button(
                    onClick = onChooseLocalVideo,
                    colors = ButtonDefaults.colors(
                        containerColor = LiliPrimary,
                        contentColor = LiliBackground,
                        focusedContainerColor = LiliPrimary,
                        focusedContentColor = LiliBackground,
                    ),
                ) {
                    Text("Choisir un fichier vidéo")
                }
                localPlaybackError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LiliError,
                    )
                }
            }
        }
    }
}
