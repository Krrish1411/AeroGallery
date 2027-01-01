package io.github.krrish1411.aerogallery.ui.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.components.AeroProgressBanner
import io.github.krrish1411.aerogallery.ui.components.SlidingSegmentedPill
import io.github.krrish1411.aerogallery.ui.components.rememberThumbRequest
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

private object DuplicatesScanCache {
    @Volatile var cachedMediaSignature: Int = 0
    @Volatile var exactGroups: List<List<MediaItem>>? = null
    @Volatile var similarGroups: List<List<MediaItem>>? = null

    fun invalidate() {
        cachedMediaSignature = 0
        exactGroups = null
        similarGroups = null
    }
}

/**
 * Fast non-blocking Duplicate Finder (SHA-256 Exact & bounds-sampled 64px perceptual dHash).
 * Ranks Keep by highest resolution then file size, skips blank uniform images, and caches results.
 */
@Composable
fun DuplicatesScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onPreviewItem: (MediaItem) -> Unit = {},
    onTrashExtras: suspend (List<MediaItem>) -> Int,
) {
    val colors = Aero.colors
    val scope = rememberCoroutineScope()
    var modeIndex by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var scanTotal by remember { mutableIntStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf<List<List<MediaItem>>>(emptyList()) }
    var isTrashing by remember { mutableStateOf(false) }

    LaunchedEffect(media, modeIndex) {
        val mediaSig = DuplicateRankingHelper.mediaSignature(media)
        if (DuplicatesScanCache.cachedMediaSignature != mediaSig) {
            DuplicatesScanCache.invalidate()
            DuplicatesScanCache.cachedMediaSignature = mediaSig
        }
        val cached = if (modeIndex == 0) DuplicatesScanCache.exactGroups else DuplicatesScanCache.similarGroups
        if (cached != null) {
            groups = cached
            scanning = false
            return@LaunchedEffect
        }
        scanning = true
        scannedCount = 0
        groups = emptyList()
        val computed = withContext(Dispatchers.IO) {
            val safe = media.filterNot { it.path.contains("/.avlt/") || it.sizeBytes <= 0L }
            val rawGroups = if (modeIndex == 0) {
                val buckets = safe.groupBy { it.sizeBytes }.values.filter { it.size > 1 }
                val candidates = buckets.flatten()
                scanTotal = candidates.size
                val hashed = mutableListOf<Pair<MediaItem, String>>()
                candidates.forEachIndexed { idx, item ->
                    coroutineContext.ensureActive()
                    val hash = runCatching { AeroRustBridge.computeSha256(File(item.path)) }.getOrDefault("")
                    if (hash.isNotEmpty()) hashed.add(item to hash)
                    if (idx % 3 == 0 || idx == candidates.lastIndex) {
                        withContext(Dispatchers.Main) { scannedCount = idx + 1; currentName = item.displayName }
                    }
                }
                hashed.groupBy { it.second }.values.filter { it.size > 1 }.map { list -> list.map { it.first } }
            } else {
                val images = safe.filter { !it.isVideo }
                scanTotal = images.size
                findDhashNearDuplicates(images) { done, name ->
                    scannedCount = done
                    currentName = name
                }
            }
            rawGroups.map { grp -> DuplicateRankingHelper.rankDuplicates(grp) }
        }
        if (modeIndex == 0) DuplicatesScanCache.exactGroups = computed else DuplicatesScanCache.similarGroups = computed
        groups = computed
        scanning = false
    }

    val reclaimableBytes = remember(groups) { groups.sumOf { grp -> grp.drop(1).sumOf { it.sizeBytes } } }

    Column(modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
            Column {
                Text("Duplicate Finder", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text(
                    text = if (scanning) "Scanning..." else "${groups.size} groups · ${formatBytes(reclaimableBytes)} reclaimable",
                    style = MaterialTheme.typography.labelMedium.tnum(),
                    color = colors.textSecondary,
                )
            }
        }

        SlidingSegmentedPill(
            options = listOf("Exact (SHA-256)", "Similar (dHash)"),
            selectedIndex = modeIndex,
            onSelected = { modeIndex = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )

        if (scanning && scanTotal > 0) {
            AeroProgressBanner(
                title = if (modeIndex == 0) "Hashing exact copies" else "Comparing visual similarity",
                processed = scannedCount,
                total = scanTotal,
                subtitle = currentName,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        Spacer(Modifier.height(4.dp))

        if (!scanning && groups.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (modeIndex == 0) "No exact duplicates found" else "No similar photos found", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(groups, key = { it.first().id }) { group ->
                    val extras = group.drop(1)
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("${group.size} matching items · ${formatBytes(group.first().sizeBytes)} ref", style = MaterialTheme.typography.titleMedium.tnum(), color = colors.textPrimary)
                        DupItemRow(group.first(), "Keep", colors.success, onPreviewItem)
                        extras.forEach { dup -> DupItemRow(dup, "Extra", colors.textSecondary, onPreviewItem) }
                        Button(
                            enabled = !isTrashing,
                            onClick = {
                                isTrashing = true
                                scope.launch {
                                    try {
                                        val trashed = onTrashExtras(extras)
                                        if (trashed > 0) DuplicatesScanCache.invalidate()
                                    } finally {
                                        isTrashing = false
                                    }
                                }
                            },
                            shape = RoundedCornerShape(AeroTokens.RadiusPill),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.onAccent),
                        ) { Text("Trash ${extras.size} Extra(s)") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DupItemRow(item: MediaItem, tag: String, tagColor: androidx.compose.ui.graphics.Color, onPreview: (MediaItem) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPreview(item) }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val req = rememberThumbRequest(item.contentUri, item.id.toString(), 180)
        AsyncImage(model = req, contentDescription = item.displayName, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.displayName, style = MaterialTheme.typography.bodyMedium, color = Aero.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = if (item.width > 0 && item.height > 0) "${item.width}×${item.height} · ${formatBytes(item.sizeBytes)}" else formatBytes(item.sizeBytes)
            Text("$tag · $detail", style = MaterialTheme.typography.labelSmall.tnum(), color = tagColor)
        }
    }
}

private suspend fun findDhashNearDuplicates(
    images: List<MediaItem>,
    onProgress: suspend (Int, String) -> Unit,
): List<List<MediaItem>> {
    val hashed = mutableListOf<Pair<MediaItem, Long>>()
    images.forEachIndexed { idx, item ->
        coroutineContext.ensureActive()
        val hash = computeFastDhash(item.path)
        if (hash != null) hashed.add(item to hash)
        if (idx % 5 == 0 || idx == images.lastIndex) {
            withContext(Dispatchers.Main) { onProgress(idx + 1, item.displayName) }
        }
    }
    val visited = BooleanArray(hashed.size)
    val result = mutableListOf<List<MediaItem>>()
    for (i in hashed.indices) {
        coroutineContext.ensureActive()
        if (visited[i]) continue
        visited[i] = true
        val cluster = mutableListOf(hashed[i].first)
        val refHash = hashed[i].second
        for (j in i + 1 until hashed.size) {
            if (!visited[j] && (refHash xor hashed[j].second).countOneBits() <= 5) {
                visited[j] = true
                cluster.add(hashed[j].first)
            }
        }
        if (cluster.size > 1) result.add(cluster)
    }
    return result
}

private fun computeFastDhash(path: String): Long? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
    val tiny = Bitmap.createScaledBitmap(raw, 9, 8, true)
    if (tiny !== raw) raw.recycle()
    val gray = ByteArray(72)
    val lumaSamples = DoubleArray(72)
    for (y in 0 until 8) {
        for (x in 0 until 9) {
            val px = tiny.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val luma = (r * 77 + g * 150 + b * 29) shr 8
            val idx = y * 9 + x
            gray[idx] = luma.toByte()
            lumaSamples[idx] = luma.toDouble()
        }
    }
    tiny.recycle()
    if (!DuplicateRankingHelper.passesVarianceGuard(lumaSamples)) return@runCatching null
    VaultCryptoBridge.computeDhash9x8Safe(gray)
}.getOrNull()
