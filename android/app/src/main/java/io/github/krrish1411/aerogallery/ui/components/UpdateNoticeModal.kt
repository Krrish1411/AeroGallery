package io.github.krrish1411.aerogallery.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.AppStatusPayload
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.tnum

@Composable
fun UpdateNoticeModal(
    status: AppStatusPayload,
    isUpdateAvailable: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current

    val title = if (isUpdateAvailable) {
        "Update Available · v${status.latestVersionName}"
    } else {
        status.notice?.title?.ifBlank { "Notice" } ?: "Aero Gallery"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge.tnum(), color = colors.textPrimary)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isUpdateAvailable) {
                    status.changelog.forEach { bullet ->
                        Text("• $bullet", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                } else {
                    Text(
                        text = status.notice?.message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            val url = if (isUpdateAvailable) status.downloadUrl else status.notice?.actionUrl.orEmpty()
            val parsed = if (url.isNotBlank()) runCatching { Uri.parse(url) }.getOrNull() else null
            val hostAllowed = parsed?.host?.lowercase() in setOf("github.com", "raw.githubusercontent.com")
            if (parsed != null && parsed.scheme.equals("https", ignoreCase = true) && hostAllowed) {
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, parsed)) }
                    onDismiss()
                }) {
                    Text(if (isUpdateAvailable) "Download" else status.notice?.actionLabel?.ifBlank { "Open" } ?: "Open")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        },
    )
}
