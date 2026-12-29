package io.github.krrish1411.aerogallery.ui.tools

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.data.RingStreamCache
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch

/**
 * Zero-Trace Link & Public Google Drive Viewer (Phase 2 Task 2.6).
 * Uses a 50 MB circular purging cache and wipes all temp segments on close.
 */
@Composable
fun LinkViewerScreen(
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ringCache = remember { RingStreamCache(context) }
    val cacheBytes by ringCache.usedBytes.collectAsState()

    var inputUrl by remember { mutableStateOf("") }
    var activeUrl by remember { mutableStateOf<String?>(null) }
    var fallbackMessage by remember { mutableStateOf<String?>(null) }
    var probing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            scope.launch { ringCache.purgeAll() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text("Zero-Trace Link Viewer", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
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
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Circular Ring Cache: ${formatBytes(cacheBytes)} / 50 MB (auto-wiped on close)",
                    style = MaterialTheme.typography.labelMedium.tnum(),
                    color = colors.textSecondary,
                )
                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = { inputUrl = it },
                    label = { Text("Paste image, video, or public Drive URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = inputUrl.isNotBlank() && !probing,
                    onClick = {
                        probing = true
                        fallbackMessage = null
                        activeUrl = null
                        scope.launch {
                            when (val result = ringCache.probeLinkAccessibility(inputUrl)) {
                                is RingStreamCache.LinkProbeResult.Accessible -> {
                                    activeUrl = result.resolvedUrl
                                    onNotify("Link verified — streaming in zero-trace mode")
                                }

                                RingStreamCache.LinkProbeResult.PrivateDriveOrDenied -> {
                                    fallbackMessage = "Private or permission-locked Drive link — open in browser or download locally first."
                                }

                                is RingStreamCache.LinkProbeResult.Error -> {
                                    fallbackMessage = "Could not load link: ${result.message}"
                                }
                            }
                            probing = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) {
                    Text(if (probing) "Checking..." else "Open Link")
                }
            }

            fallbackMessage?.let { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                        .background(colors.warning.copy(alpha = 0.12f))
                        .border(1.dp, colors.warning.copy(alpha = 0.45f), RoundedCornerShape(AeroTokens.RadiusCard))
                        .padding(14.dp),
                ) {
                    Text(msg, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(inputUrl.trim()))) }
                    }) {
                        Text("Open in Browser")
                    }
                }
            }

            activeUrl?.let { url ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                        .background(AeroTokens.ViewerCanvas),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = url,
                        contentDescription = "Remote media preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                TextButton(onClick = {
                    scope.launch {
                        ringCache.purgeAll()
                        activeUrl = null
                        onNotify("Zero-trace cache wiped")
                    }
                }) {
                    Text("Wipe Cache Now", color = colors.danger)
                }
            }
        }
    }
}
