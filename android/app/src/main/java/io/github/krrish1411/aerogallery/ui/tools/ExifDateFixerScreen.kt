package io.github.krrish1411.aerogallery.ui.tools

import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.platform.ScopedMediaWriter
import io.github.krrish1411.aerogallery.ui.components.AeroProgressBanner
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.launch

private enum class DateFilterTab(val label: String) {
    ALL("All Issues"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    MISSING("EXIF Missing"),
}

private object ExifScanCache {
    @Volatile var hasCachedScan: Boolean = false
    @Volatile var signature: Long = 0L
    @Volatile var results: List<DateFixCandidate> = emptyList()

    fun computeSignature(media: List<MediaItem>): Long {
        var h = 1125899906842597L
        for (item in media) {
            h = 31L * h + item.id
            h = 31L * h + item.dateTakenSec
            h = 31L * h + item.dateModifiedSec
            h = 31L * h + item.sizeBytes
            h = 31L * h + item.displayName.hashCode()
        }
        return h
    }
}

@Composable
fun ExifDateFixerScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    onComplete: () -> Unit = {},
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filterTab by remember { mutableStateOf(DateFilterTab.ALL) }
    var scanning by remember { mutableStateOf(true) }
    var scannedCount by remember { mutableIntStateOf(0) }
    var scanTotal by remember { mutableIntStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf<List<DateFixCandidate>>(emptyList()) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var fixing by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var fixedCount by remember { mutableIntStateOf(0) }
    var fixTotal by remember { mutableIntStateOf(0) }
    var pendingConsentIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var pendingAlreadyFixedIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var pendingOriginalTotal by rememberSaveable { mutableIntStateOf(0) }
    var scanTrigger by rememberSaveable { mutableIntStateOf(0) }

    val writeConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val retryIds = pendingConsentIds.toSet()
        val alreadyFixed = pendingAlreadyFixedIds.toSet()
        val origTotal = pendingOriginalTotal
        pendingConsentIds = emptyList()
        pendingAlreadyFixedIds = emptyList()
        pendingOriginalTotal = 0
        val sourcePool = candidates.ifEmpty { ExifScanCache.results }
        val retryBatch = sourcePool.filter { it.item.id in retryIds }
        if (result.resultCode == Activity.RESULT_OK && retryBatch.isNotEmpty()) {
            fixing = true
            scope.launch {
                val succeeded = alreadyFixed.toMutableSet()
                retryBatch.forEachIndexed { idx, candidate ->
                    currentName = candidate.item.displayName
                    if (ExifDateScanner.applyFix(context, candidate) == ExifFixResult.FIXED) {
                        succeeded.add(candidate.item.id)
                    }
                    fixedCount = alreadyFixed.size + idx + 1
                }
                candidates = candidates.filterNot { succeeded.contains(it.item.id) }
                ExifScanCache.results = ExifScanCache.results.filterNot { succeeded.contains(it.item.id) }
                selectedIds = emptySet()
                fixing = false
                onComplete()
                onNotify("Fixed ${succeeded.size} of $origTotal file(s)")
            }
        } else {
            candidates = candidates.filterNot { alreadyFixed.contains(it.item.id) }
            ExifScanCache.results = ExifScanCache.results.filterNot { alreadyFixed.contains(it.item.id) }
            selectedIds = emptySet()
            fixing = false
            if (alreadyFixed.isNotEmpty()) onComplete()
            onNotify("Fixed ${alreadyFixed.size} of $origTotal file(s)")
        }
    }

    LaunchedEffect(scanTrigger) {
        val sig = ExifScanCache.computeSignature(media)
        if (scanTrigger == 0 && ExifScanCache.hasCachedScan && ExifScanCache.signature == sig) {
            candidates = ExifScanCache.results
            selectedIds = candidates.filter { it.issue == DateIssueKind.MISSING_EXIF }.map { it.item.id }.toSet()
            scanning = false
            return@LaunchedEffect
        }
        scanning = true
        val scanned = ExifDateScanner.scanMedia(context, media) { done, total, name ->
            scannedCount = done
            scanTotal = total
            currentName = name
        }
        ExifScanCache.hasCachedScan = true
        ExifScanCache.signature = sig
        ExifScanCache.results = scanned
        candidates = scanned
        // Only pre-select items missing EXIF DateTimeOriginal (never overwrite valid camera dates silently).
        selectedIds = candidates.filter { it.issue == DateIssueKind.MISSING_EXIF }.map { it.item.id }.toSet()
        scanning = false
    }

    val filtered = remember(candidates, filterTab) {
        when (filterTab) {
            DateFilterTab.ALL -> candidates
            DateFilterTab.PHOTOS -> candidates.filter { !it.item.isVideo }
            DateFilterTab.VIDEOS -> candidates.filter { it.item.isVideo }
            DateFilterTab.MISSING -> candidates.filter { it.issue == DateIssueKind.MISSING_EXIF }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
                Column {
                    Text("EXIF Date Fixer", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                    Text(if (scanning) "Scanning..." else "${filtered.size} issue(s) found", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
                }
            }
            if (!scanning && filtered.isNotEmpty()) {
                val allFilteredSelected = filtered.isNotEmpty() && filtered.all { it.item.id in selectedIds }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scanTrigger++ }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Rescan", tint = colors.textPrimary)
                    }
                    TextButton(onClick = {
                        val filteredIds = filtered.map { it.item.id }.toSet()
                        selectedIds = if (allFilteredSelected) selectedIds - filteredIds else selectedIds + filteredIds
                    }) { Text(if (allFilteredSelected) "Clear" else "Select All") }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DateFilterTab.entries.forEach { tab ->
                val active = tab == filterTab
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(if (active) colors.accent else colors.bgSurfaceAlt)
                        .clickable { filterTab = tab }.padding(horizontal = 12.dp, vertical = 7.dp),
                ) { Text(tab.label, style = MaterialTheme.typography.labelMedium, color = if (active) colors.onAccent else colors.textSecondary) }
            }
        }

        if (scanning && scanTotal > 0) {
            AeroProgressBanner("Checking EXIF & file dates", scannedCount, scanTotal, currentName, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        } else if (fixing && fixTotal > 0) {
            AeroProgressBanner("Fixing dates & timestamps", fixedCount, fixTotal, currentName, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }

        Spacer(Modifier.height(6.dp))

        if (!scanning && filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("All detected dates look accurate", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.item.id }) { candidate ->
                    val checked = selectedIds.contains(candidate.item.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface)
                            .border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                            .clickable(enabled = !fixing) {
                                selectedIds = if (checked) selectedIds - candidate.item.id else selectedIds + candidate.item.id
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !fixing,
                            onCheckedChange = {
                                selectedIds = if (checked) selectedIds - candidate.item.id else selectedIds + candidate.item.id
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(candidate.item.displayName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val oldDate = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(candidate.item.dateTakenSec * 1000L))
                            Text("$oldDate → ${candidate.parsedDisplayDate} · ${candidate.issue.badge}", style = MaterialTheme.typography.labelMedium.tnum(), color = if (candidate.issue == DateIssueKind.MISSING_EXIF) colors.warning else colors.accent)
                        }
                    }
                }
            }
        }

        if (!scanning && filtered.isNotEmpty()) {
            val batch = filtered.filter { selectedIds.contains(it.item.id) }
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Button(
                    enabled = !fixing && batch.isNotEmpty(),
                    onClick = { showConfirmDialog = true },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                ) { Text(if (fixing) "Fixing... $fixedCount / $fixTotal" else "Fix Selected (${batch.size})") }
            }
            if (showConfirmDialog && batch.isNotEmpty()) {
                AlertDialog(
                    onDismissRequest = { showConfirmDialog = false },
                    containerColor = colors.bgSurface,
                    title = { Text("Update dates for ${batch.size} file(s)?", color = colors.textPrimary) },
                    text = { Text("EXIF and file timestamps will be updated to match each filename.", color = colors.textSecondary) },
                    confirmButton = {
                        TextButton(onClick = {
                            showConfirmDialog = false
                            fixing = true; fixedCount = 0; fixTotal = batch.size
                            scope.launch {
                                val succeededIds = mutableSetOf<Long>()
                                val needsConsent = mutableListOf<DateFixCandidate>()
                                batch.forEachIndexed { idx, candidate ->
                                    currentName = candidate.item.displayName
                                    when (ExifDateScanner.applyFix(context, candidate)) {
                                        ExifFixResult.FIXED -> succeededIds.add(candidate.item.id)
                                        ExifFixResult.NEEDS_WRITE_CONSENT -> needsConsent.add(candidate)
                                        ExifFixResult.FAILED -> Unit
                                    }
                                    fixedCount = idx + 1
                                }
                                if (needsConsent.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    pendingConsentIds = needsConsent.map { it.item.id }
                                    pendingAlreadyFixedIds = succeededIds.toList()
                                    pendingOriginalTotal = batch.size
                                    val sender = runCatching {
                                        ScopedMediaWriter.createWriteIntentSender(
                                            context,
                                            needsConsent.map { it.item.contentUri },
                                        )
                                    }.getOrNull()
                                    if (sender != null) {
                                        writeConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                        return@launch
                                    }
                                }
                                candidates = candidates.filterNot { succeededIds.contains(it.item.id) }
                                ExifScanCache.results = ExifScanCache.results.filterNot { succeededIds.contains(it.item.id) }
                                selectedIds = emptySet()
                                fixing = false
                                onComplete()
                                onNotify("Fixed ${succeededIds.size} of ${batch.size} file(s)")
                            }
                        }) { Text("Fix Dates") }
                    },
                    dismissButton = { TextButton(onClick = { showConfirmDialog = false }) { Text("Cancel") } },
                )
            }
        }
    }
}
