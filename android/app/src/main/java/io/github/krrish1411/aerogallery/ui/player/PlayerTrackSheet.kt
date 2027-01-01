package io.github.krrish1411.aerogallery.ui.player

import androidx.annotation.OptIn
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import io.github.krrish1411.aerogallery.ui.theme.tnum

enum class VideoAspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    CROP("Crop"),
    RATIO_16_9("16:9"),
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun PlayerTrackSheet(
    speed: Float,
    aspectMode: VideoAspectMode,
    sleepTimerMinutes: Int,
    onSpeedChange: (Float) -> Unit,
    onAspectChange: (VideoAspectMode) -> Unit,
    onPickSubtitleFile: () -> Unit,
    onSleepTimerChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    player: ExoPlayer? = null,
) {
    val colors = Aero.colors
    val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)
    val timers = listOf(0, 15, 30, 60)

    var currentTracks by remember(player) { mutableStateOf(player?.currentTracks) }
    DisposableEffect(player) {
        if (player == null) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) { currentTracks = tracks }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val audioGroups = currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_AUDIO } ?: emptyList()
    val textGroups = currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT } ?: emptyList()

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

            if (audioGroups.isNotEmpty() && player != null) {
                TrackGroupSelector("Audio Track", audioGroups, allowOff = false) { group, index ->
                    val params = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(index)))
                        .build()
                    player.trackSelectionParameters = params
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Subtitles", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                if (textGroups.isNotEmpty() && player != null) {
                    TrackGroupSelector("Embedded", textGroups, allowOff = true, onDisable = {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    }) { group, index ->
                        val params = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(index)))
                            .build()
                        player.trackSelectionParameters = params
                    }
                }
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

@OptIn(UnstableApi::class)
@Composable
private fun TrackGroupSelector(
    label: String,
    groups: List<Tracks.Group>,
    allowOff: Boolean,
    onDisable: () -> Unit = {},
    onSelect: (Tracks.Group, Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Aero.colors.textSecondary)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (allowOff) {
                val noneSelected = groups.none { it.isSelected }
                OptionChip("Off", noneSelected) { onDisable() }
            }
            groups.forEachIndexed { gIdx, group ->
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val title = listOfNotNull(
                        fmt.label,
                        fmt.language?.uppercase(),
                        fmt.sampleMimeType?.substringAfterLast('/')?.uppercase(),
                    ).joinToString(" · ").ifBlank { "Track ${gIdx + 1}" }
                    OptionChip(title, group.isTrackSelected(i)) { onSelect(group, i) }
                }
            }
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
