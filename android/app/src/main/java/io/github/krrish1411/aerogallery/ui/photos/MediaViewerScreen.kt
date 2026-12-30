package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.AeroGalleryApp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatDuration
import io.github.krrish1411.aerogallery.platform.IntentBridge
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Fullscreen Universal Media Viewer (DESIGN.md Section 6 & Phase 1 Zoom + Video Play Overlay).
 */
@Composable
fun MediaViewerScreen(
    items: List<MediaItem>,
    initialIndex: Int,
    onBack: () -> Unit,
    onShare: (MediaItem) -> Unit,
    onEditPlaceholder: (MediaItem) -> Unit,
    onOpenInfo: (MediaItem) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
    onDelete: (MediaItem) -> Unit,
    onOpenVideo: (MediaItem) -> Unit = onEditPlaceholder,
    onNotify: (String) -> Unit = {},
) {
    if (items.isEmpty()) {
        onBack()
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeStart = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { items.size })
    var chromeVisible by remember { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var currentPageScale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(pagerState.currentPage) {
        currentPageScale = 1f
        dragOffsetY = 0f
    }

    val currentItem = items[pagerState.currentPage]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AeroTokens.ViewerCanvas),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentPageScale <= 1.02f,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffsetY.coerceAtLeast(0f).roundToInt()) },
        ) { page ->
            val media = items[page]
            if (media.isVideo) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(media.id) {
                            detectTapGestures(onTap = { chromeVisible = !chromeVisible })
                        }
                        .pointerInput(media.id) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, delta ->
                                    dragOffsetY = (dragOffsetY + delta).coerceIn(-220f, 360f)
                                },
                                onDragEnd = {
                                    when {
                                        dragOffsetY > 180f -> onBack()
                                        dragOffsetY < -120f -> onOpenInfo(media)
                                    }
                                    dragOffsetY = 0f
                                },
                                onDragCancel = { dragOffsetY = 0f },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = media.contentUri,
                        contentDescription = media.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    FloatingActionButton(
                        onClick = { onOpenVideo(media) },
                        shape = CircleShape,
                        containerColor = Color(0xE6141418),
                        contentColor = Color.White,
                        modifier = Modifier.size(68.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Play video",
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    if (media.durationMs > 0L) {
                        Text(
                            text = formatDuration(media.durationMs),
                            style = MaterialTheme.typography.labelMedium.tnum(),
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .offset(y = 54.dp)
                                .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                }
            } else {
                ZoomablePhotoPage(
                    media = media,
                    isCurrentPage = page == pagerState.currentPage,
                    onScaleChanged = { newScale ->
                        if (page == pagerState.currentPage) currentPageScale = newScale
                    },
                    onTap = { chromeVisible = !chromeVisible },
                    onDismissDragY = { dy ->
                        if (page == pagerState.currentPage) dragOffsetY = dy
                    },
                    onDismiss = onBack,
                    onOpenInfo = { onOpenInfo(media) },
                )
            }
        }

        AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).statusBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Text(currentItem.displayName, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Clean Share (No EXIF)") },
                            onClick = {
                                menuExpanded = false
                                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    val src = java.io.File(currentItem.path)
                                    val cleanDir = java.io.File(context.cacheDir, "clean_share").apply { mkdirs() }
                                    val cleanOut = java.io.File(cleanDir, "clean_${src.nameWithoutExtension}.jpg")
                                    val ok = io.github.krrish1411.aerogallery.bridge.AeroRustBridge.stripExifToFile(src, cleanOut)
                                    launch(kotlinx.coroutines.Dispatchers.Main) {
                                        if (ok) {
                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                cleanOut,
                                            )
                                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "image/jpeg"
                                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(android.content.Intent.createChooser(shareIntent, "Clean Share (No EXIF)"))
                                        } else {
                                            onNotify("Could not strip EXIF for this file")
                                        }
                                    }
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Open in External Editor") },
                            onClick = {
                                menuExpanded = false
                                scope.launch {
                                    val app = context.applicationContext as AeroGalleryApp
                                    val ok = IntentBridge.openInExternalEditor(context, currentItem, app.cacheManager)
                                    if (!ok) onNotify("No external editor found")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Set as Wallpaper") },
                            onClick = {
                                menuExpanded = false
                                scope.launch {
                                    val ok = IntentBridge.setAsWallpaper(context, currentItem)
                                    onNotify(if (ok) "Wallpaper updated" else "Could not set wallpaper")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Use As...") },
                            onClick = {
                                menuExpanded = false
                                val ok = IntentBridge.openUseAsChooser(context, currentItem)
                                if (!ok) onNotify("No app available for this action")
                            },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(AeroTokens.RadiusPill)).background(Color(0xE6141418)).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ViewerPillButton(Icons.Outlined.Share, "Share") { onShare(currentItem) }
                ViewerPillButton(Icons.Outlined.Edit, "Edit") { onEditPlaceholder(currentItem) }
                ViewerPillButton(Icons.Outlined.Info, "Info") { onOpenInfo(currentItem) }
                ViewerPillButton(
                    icon = if (currentItem.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                    description = "Favorite",
                    tint = if (currentItem.isFavorite) Color(0xFFF87171) else Color.White,
                ) { onToggleFavorite(currentItem) }
                ViewerPillButton(icon = Icons.Outlined.DeleteOutline, description = "Delete", tint = Color(0xFFF87171)) { onDelete(currentItem) }
            }
        }
    }
}

@Composable
private fun ViewerPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(imageVector = icon, contentDescription = description, tint = tint)
    }
}
