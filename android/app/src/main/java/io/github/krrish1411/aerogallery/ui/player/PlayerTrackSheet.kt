package io.github.krrish1411.aerogallery.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

enum class VideoAspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    CROP("Crop"),
    RATIO_16_9("16:9"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerTrackSheet(
    speed: Float,
    aspectMode: VideoAspectMode,
    subtitleOffsetMs: Int,
    sleepTimerMinutes: Int,
    onSpeedChange: (Float) -> Unit,
    onAspectChange: (VideoAspectMode) -> Unit,
    onSubtitleOffsetChange: (Int) -> Unit,
    onPickSubtitleFile: () -> Unit,
    onSleepTimerChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)
    val timers = listOf(0, 15, 30, 60)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = AeroTokens.RadiusSheetTop, topEnd = AeroTokens.RadiusSheetTop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Playback & Tracks", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Playback Speed", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    speeds.forEach { s ->
                        OptionChip("${s}x", speed == s) { onSpeedChange(s) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoAspectMode.entries.forEach { mode ->
                        OptionChip(mode.label, aspectMode == mode) { onAspectChange(mode) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Subtitle Sync Offset", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    Text("${subtitleOffsetMs} ms", style = MaterialTheme.typography.labelMedium.tnum(), color = colors.textPrimary)
                }
                Slider(
                    value = subtitleOffsetMs.toFloat(),
                    onValueChange = { onSubtitleOffsetChange(it.toInt()) },
                    valueRange = -5000f..5000f,
                )
                TextButton(onClick = onPickSubtitleFile) {
                    Text("Load External Subtitle (.srt / .ass / .vtt)")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sleep Timer", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    timers.forEach { mins ->
                        OptionChip(if (mins == 0) "Off" else "${mins}m", sleepTimerMinutes == mins) {
                            onSleepTimerChange(mins)
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun OptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = Aero.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(AeroTokens.RadiusPill))
            .background(if (selected) colors.accent else colors.bgSurfaceAlt)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.tnum(),
            color = if (selected) colors.onAccent else colors.textPrimary,
        )
    }
}
