package io.github.krrish1411.aerogallery.ui.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.bridge.AeroRustBridge
import io.github.krrish1411.aerogallery.bridge.VaultCryptoBridge
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.data.formatBytes
import io.github.krrish1411.aerogallery.ui.components.SlidingSegmentedPill
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Exact (SHA-256) & Similar (perceptual dHash, Hamming <= 5) Duplicate Finder.
 * Strictly skips Vault directory (`/.avlt/`).
 */
@Composable
fun DuplicatesScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onTrashExtras: (List<MediaItem>) -> Unit,
) {
    val colors = Aero.colors
    var modeIndex by remember { mutableIntStateOf(0) } // 0 = Exact SHA-256, 1 = Similar dHash
    var scanning by remember { mutableStateOf(true) }
    var groups by remember { mutableStateOf<List<List<MediaItem>>>(emptyList()) }

    LaunchedEffect(media, modeIndex) {
        scanning = true
        groups = withContext(Dispatchers.IO) {
            val safe = media.filterNot { it.path.contains("/.avlt/") || it.sizeBytes <= 0L }
            if (modeIndex == 0) {
                safe.groupBy { it.sizeBytes }.values.filter { it.size > 1 }.flatMap { bucket ->
                    bucket.groupBy { item -> runCatching { AeroRustBridge.computeSha256(File(item.path)) }.getOrDefault("") }
                        .filterKeys { it.isNotEmpty() }.values.filter { it.size > 1 }
                }
            } else {
                findDhashNearDuplicates(safe.filter { !it.isVideo })
            }
        }
        scanning = false
    }

    val reclaimableBytes = remember(groups) { groups.sumOf { grp -> grp.drop(1).sumOf { it.sizeBytes } } }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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

        Spacer(Modifier.height(6.dp))

        if (!scanning && groups.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (modeIndex == 0) "No exact duplicates found" else "No similar photos found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(groups) { group ->
                    val extras = group.drop(1)
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("${group.size} matching items · ${formatBytes(group.first().sizeBytes)} ref", style = MaterialTheme.typography.titleMedium.tnum(), color = colors.textPrimary)
                        Text("Keep: ${group.first().displayName}", style = MaterialTheme.typography.bodyMedium, color = colors.success)
                        extras.forEach { dup -> Text("Extra: ${dup.displayName}", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary) }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { onTrashExtras(extras) },
                            shape = RoundedCornerShape(AeroTokens.RadiusPill),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.danger, contentColor = colors.onAccent),
                        ) { Text("Trash ${extras.size} Extra(s)") }
                    }
                }
            }
        }
    }
}

private fun findDhashNearDuplicates(images: List<MediaItem>): List<List<MediaItem>> {
    val hashed = images.mapNotNull { item ->
        val hash = computeItemDhash(item.path) ?: return@mapNotNull null
        item to hash
    }
    val visited = BooleanArray(hashed.size)
    val result = mutableListOf<List<MediaItem>>()
    for (i in hashed.indices) {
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

private fun computeItemDhash(path: String): Long? = runCatching {
    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
    val raw = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
    val tiny = Bitmap.createScaledBitmap(raw, 9, 8, true)
    if (tiny !== raw) raw.recycle()
    val gray = ByteArray(72)
    for (y in 0 until 8) {
        for (x in 0 until 9) {
            val px = tiny.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            gray[y * 9 + x] = ((r * 77 + g * 150 + b * 29) shr 8).toByte()
        }
    }
    tiny.recycle()
    VaultCryptoBridge.computeDhash9x8Safe(gray)
}.getOrNull()
