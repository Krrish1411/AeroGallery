package io.github.krrish1411.aerogallery.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

@Composable
fun BatchJxlConverterScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val jpegCandidates = remember(media) {
        media.filterNot { it.isVideo || it.isJxl || it.path.contains("/.avlt/") }
            .filter { it.mimeType.equals("image/jpeg", ignoreCase = true) || it.displayName.endsWith(".jpg", true) || it.displayName.endsWith(".jpeg", true) }
    }
    val totalBytes = remember(jpegCandidates) { jpegCandidates.sumOf { it.sizeBytes } }
    val estimatedSaveBytes = (totalBytes * 0.22).toLong()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text("Batch JXL Converter", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                    .background(colors.bgSurface)
                    .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                    .padding(16.dp),
            ) {
                Text("${jpegCandidates.size} JPEG files eligible", style = MaterialTheme.typography.titleMedium.tnum(), color = colors.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Current size: ${formatBytes(totalBytes)}", style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.textSecondary)
                Text("Estimated lossless saving (~22%): ${formatBytes(estimatedSaveBytes)}", style = MaterialTheme.typography.bodyMedium.tnum(), color = colors.success)
            }
            Button(
                enabled = jpegCandidates.isNotEmpty(),
                onClick = { onNotify("Batch JXL queue ready for ${jpegCandidates.size} files") },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text("Estimate & Queue Conversion")
            }
        }
    }
}
