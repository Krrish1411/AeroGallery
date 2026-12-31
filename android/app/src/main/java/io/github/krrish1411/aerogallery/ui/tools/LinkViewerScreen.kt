package io.github.krrish1411.aerogallery.ui.tools

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.annotation.OptIn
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.krrish1411.aerogallery.data.RingStreamCache
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Zero-Trace Link & Public Google Drive Viewer (Phase 2 Task 2.6).
 * Disables Coil disk/memory caching for images, streams video via Media3 ExoPlayer,
 * and wipes all temp segments synchronously on close via uncancelled IO scope.
 */
@OptIn(UnstableApi::class)
@Composable
fun LinkViewerScreen(
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val ringCache = remember { RingStreamCache(context) }
    val cacheBytes by ringCache.usedBytes.collectAsState()

    var inputUrl by remember { mutableStateOf("") }
    var activeUrl by remember { mutableStateOf<String?>(null) }
    var activeContentType by remember { mutableStateOf("") }
    var fallbackMessage by remember { mutableStateOf<String?>(null) }
    var probing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            CoroutineScope(Dispatchers.IO).launch {
                ringCache.purgeAllBlocking()
            }
        }
    }

    val isVideoStream = remember(activeUrl, activeContentType) {
        val urlPath = activeUrl?.let { runCatching { Uri.parse(it).path?.lowercase().orEmpty() }.getOrDefault("") }.orEmpty()
        activeContentType.startsWith("video/") ||
            activeContentType.contains("mpegurl", ignoreCase = true) ||
            activeContentType.contains("dash+xml", ignoreCase = true) ||
            urlPath.endsWith(".mp4") || urlPath.endsWith(".webm") ||
            urlPath.endsWith(".m3u8") || urlPath.endsWith(".mpd") ||
            urlPath.endsWith(".mkv") || urlPath.endsWith(".mov")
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
                    text = "Streams directly with zero disk caching. All temporary data clears on close.",
                    style = MaterialTheme.typography.labelMedium,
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
                        activeContentType = ""
                        scope.launch {
                            when (val result = ringCache.probeLinkAccessibility(inputUrl)) {
                                is RingStreamCache.LinkProbeResult.Accessible -> {
                                    activeUrl = result.resolvedUrl
                                    activeContentType = result.contentType
                                    onNotify("Link verified. Streaming in zero-trace mode.")
                                }

                                RingStreamCache.LinkProbeResult.PrivateDriveOrDenied -> {
                                    fallbackMessage = "Private or permission-locked Drive link: open in browser or download locally first."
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
                        val parsed = runCatching { Uri.parse(inputUrl.trim()) }.getOrNull()
                        val scheme = parsed?.scheme?.lowercase()
                        if (parsed != null && (scheme == "http" || scheme == "https")) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, parsed)) }
                        } else {
                            fallbackMessage = "Only http:// and https:// links can be opened in a browser"
                        }
                    }) { Text("Open in Browser") }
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
                    if (isVideoStream) {
                        val player = remember(url) {
                            val transferListener = object : TransferListener {
                                override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
                                override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
                                override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                                    if (bytesTransferred > 0) {
                                        ringCache.recordTransferredBytes(bytesTransferred.toLong())
                                    }
                                }
                                override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
                            }
                            val httpFactory = DefaultHttpDataSource.Factory().setTransferListener(transferListener)
                            ExoPlayer.Builder(context)
                                .setAudioAttributes(AudioAttributes.DEFAULT, true)
                                .setHandleAudioBecomingNoisy(true)
                                .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
                                .build()
                                .apply {
                                    addListener(object : Player.Listener {
                                        override fun onPlayerError(error: PlaybackException) {
                                            fallbackMessage = "Stream playback error: ${error.localizedMessage ?: "unsupported format"}"
                                        }
                                    })
                                    setMediaItem(Media3Item.fromUri(url))
                                    prepare()
                                    playWhenReady = true
                                }
                        }
                        LaunchedEffect(player) {
                            while (true) {
                                val segIdx = (player.currentPosition / 10_000L).toInt()
                                ringCache.purgeBeforeSegment(segIdx)
                                delay(5_000L)
                            }
                        }
                        DisposableEffect(lifecycleOwner, player) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                                    player.pause()
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                        }
                        DisposableEffect(activity) {
                            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                        }
                        DisposableEffect(player) {
                            onDispose {
                                player.release()
                                CoroutineScope(Dispatchers.IO).launch { ringCache.purgeAllBlocking() }
                            }
                        }
                        AndroidView(
                            factory = { ctx -> PlayerView(ctx).apply { this.player = player } },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val zeroTraceRequest = remember(url) {
                            ImageRequest.Builder(context)
                                .data(url)
                                .diskCachePolicy(CachePolicy.DISABLED)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .build()
                        }
                        AsyncImage(
                            model = zeroTraceRequest,
                            contentDescription = "Remote media preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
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
