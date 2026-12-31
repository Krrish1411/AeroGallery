package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.AeroGalleryApp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.platform.IntentBridge
import io.github.krrish1411.aerogallery.ui.components.ImmersiveSystemBarsEffect
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.delay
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
    LaunchedEffect(items.isEmpty()) {
        if (items.isEmpty()) onBack()
    }
    if (items.isEmpty()) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeStart = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { items.size })
    var activeMediaId by remember { mutableLongStateOf(items[safeStart].id) }
    var chromeVisible by remember { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var currentPageScale by remember { mutableFloatStateOf(1f) }
    var interactionTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState.currentPage, items) {
        if (pagerState.currentPage in items.indices) {
            activeMediaId = items[pagerState.currentPage].id
        }
        currentPageScale = 1f
        dragOffsetY = 0f
    }

    LaunchedEffect(items) {
        val targetIdx = items.indexOfFirst { it.id == activeMediaId }
        if (targetIdx >= 0 && targetIdx != pagerState.currentPage) {
            pagerState.scrollToPage(targetIdx)
        }
    }

    val currentItem = items.getOrNull(pagerState.currentPage.coerceIn(0, items.lastIndex)) ?: items.first()
    ImmersiveSystemBarsEffect(hideSystemBars = !chromeVisible)

    LaunchedEffect(chromeVisible, currentItem.id, currentItem.isVideo, menuExpanded, interactionTick) {
        if (chromeVisible && currentItem.isVideo && !menuExpanded) {
            delay(2_800L)
            chromeVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AeroTokens.ViewerCanvas),
    ) {
        HorizontalPager(
            state = pagerState,
            key = { page -> items.getOrNull(page)?.id ?: "missing_$page" },
            userScrollEnabled = currentPageScale <= 1.02f,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, dragOffsetY.coerceAtLeast(0f).roundToInt()) },
        ) { page ->
            val media = items.getOrNull(page) ?: return@HorizontalPager
            if (media.isVideo) {
                InlineVideoPagerPage(
                    media = media,
                    isCurrentPage = page == pagerState.currentPage,
                    chromeVisible = chromeVisible,
                    onToggleChrome = {
                        chromeVisible = !chromeVisible
                        interactionTick++
                    },
                    onOpenProPlayer = { onOpenVideo(media) },
                    onDismissDragY = { dy ->
                        if (page == pagerState.currentPage) dragOffsetY = dy
                    },
                    onDismiss = onBack,
                    onOpenInfo = { onOpenInfo(media) },
                    onUserInteraction = { interactionTick++ },
                )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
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
                                    val app = context.applicationContext as AeroGalleryApp
                                    val cleanDir = app.cacheManager.getShareTempDir()
                                    val ext = when (src.extension.lowercase()) {
                                        "png" -> "png"
                                        "webp" -> "webp"
                                        else -> "jpg"
                                    }
                                    val mime = when (ext) {
                                        "png" -> "image/png"
                                        "webp" -> "image/webp"
                                        else -> "image/jpeg"
                                    }
                                    val cleanOut = java.io.File(cleanDir, "share_${java.util.UUID.randomUUID().toString().take(8)}.$ext")
                                    val ok = io.github.krrish1411.aerogallery.bridge.AeroRustBridge.stripExifToFile(src, cleanOut)
                                    launch(kotlinx.coroutines.Dispatchers.Main) {
                                        if (ok) {
                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                cleanOut,
                                            )
                                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = mime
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
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ViewerFilmstripScrubber(
                    items = items,
                    currentIndex = pagerState.currentPage,
                    onSelectIndex = { targetIdx ->
                        interactionTick++
                        scope.launch { pagerState.scrollToPage(targetIdx) }
                    },
                )
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(AeroTokens.RadiusPill)).background(AeroTokens.ViewerFab).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ViewerPillButton(Icons.Outlined.Share, "Share") { onShare(currentItem) }
                    ViewerPillButton(Icons.Outlined.Edit, "Edit") { onEditPlaceholder(currentItem) }
                    ViewerPillButton(Icons.Outlined.Info, "Info") { onOpenInfo(currentItem) }
                    ViewerPillButton(
                        icon = if (currentItem.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                        description = "Favorite",
                        tint = if (currentItem.isFavorite) AeroTokens.ViewerDanger else Color.White,
                    ) { onToggleFavorite(currentItem) }
                    ViewerPillButton(icon = Icons.Outlined.DeleteOutline, description = "Delete", tint = AeroTokens.ViewerDanger) { onDelete(currentItem) }
                }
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
