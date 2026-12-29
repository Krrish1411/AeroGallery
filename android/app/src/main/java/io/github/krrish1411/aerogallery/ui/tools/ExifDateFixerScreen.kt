package io.github.krrish1411.aerogallery.ui.tools

import android.media.MediaScannerConnection
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import io.github.krrish1411.aerogallery.data.MediaItem
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

private val dateRegex = Regex("(?:IMG|VID)[-_](\\d{8})")

@Composable
fun ExifDateFixerScreen(
    media: List<MediaItem>,
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val candidates = remember(media) {
        media.filterNot { it.path.contains("/.avlt/") }.mapNotNull { item ->
            val match = dateRegex.find(item.displayName) ?: return@mapNotNull null
            item to match.groupValues[1]
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary) }
            Column {
                Text("EXIF Date Fixer", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                Text("${candidates.size} date-recoverable file(s)", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textSecondary)
            }
        }

        if (candidates.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No broken WhatsApp/transferred dates found", style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(candidates, key = { it.first.id }) { (item, ymd) ->
                    val year = ymd.substring(0, 4)
                    val month = ymd.substring(4, 6)
                    val day = ymd.substring(6, 8)
                    val pretty = "$year-$month-$day"
                    val exifDate = "$year:$month:$day 12:00:00"

                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(AeroTokens.RadiusCard))
                            .background(colors.bgSurface).border(1.dp, colors.borderHairline, RoundedCornerShape(AeroTokens.RadiusCard))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.displayName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Detected date: $pretty", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.success)
                        }
                        TextButton(onClick = {
                            scope.launch(Dispatchers.IO) {
                                val ok = runCatching {
                                    if (!item.isVideo) {
                                        val exif = ExifInterface(item.path)
                                        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDate)
                                        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDate)
                                        exif.saveAttributes()
                                    }
                                    val ts = SimpleDateFormat("yyyyMMdd", Locale.US).parse(ymd)?.time
                                    if (ts != null) File(item.path).setLastModified(ts)
                                    MediaScannerConnection.scanFile(context, arrayOf(item.path), null, null)
                                    true
                                }.getOrDefault(false)
                                withContext(Dispatchers.Main) {
                                    onNotify(if (ok) "Updated EXIF & timestamp to $pretty" else "Could not update file date")
                                }
                            }
                        }) { Text("Fix") }
                    }
                }
            }
        }
    }
}
