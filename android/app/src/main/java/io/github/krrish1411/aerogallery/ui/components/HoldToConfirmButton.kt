package io.github.krrish1411.aerogallery.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens
import kotlinx.coroutines.launch

/**
 * Mandatory 1.2s Hold-to-Confirm destructive action button (DESIGN.md Section 5).
 * Crimson progress fill + haptic feedback on completion.
 */
@Composable
fun HoldToConfirmButton(
    label: String,
    icon: ImageVector,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdDurationMs: Int = AeroTokens.DurationHoldConfirm,
) {
    val colors = Aero.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val currentOnConfirmed by rememberUpdatedState(onConfirmed)
    var showA11yConfirmDialog by remember { mutableStateOf(false) }

    val shape = RoundedCornerShape(AeroTokens.RadiusPill)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(if (enabled) colors.danger.copy(alpha = 0.12f) else colors.bgSurfaceAlt)
            .border(
                width = 1.dp,
                color = if (enabled) colors.danger.copy(alpha = 0.45f) else colors.borderHairline,
                shape = shape,
            )
            .semantics {
                role = Role.Button
                onClick(label = label) {
                    if (enabled) {
                        showA11yConfirmDialog = true
                        true
                    } else {
                        false
                    }
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        val animJob = scope.launch {
                            progress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = holdDurationMs,
                                    easing = LinearEasing,
                                ),
                            )
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnConfirmed()
                            progress.snapTo(0f)
                        }
                        val released = tryAwaitRelease()
                        if (released || animJob.isActive) {
                            animJob.cancel()
                            scope.launch { progress.animateTo(0f, tween(160)) }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (progress.value > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(colors.danger),
            )
        }

        val contentColor = when {
            !enabled -> colors.textSecondary
            progress.value > 0.52f -> if (colors.isDark) colors.bgCanvas else Color.White
            else -> colors.danger
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
            )
        }
    }

    if (showA11yConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showA11yConfirmDialog = false },
            containerColor = colors.bgSurface,
            title = { Text(label, color = colors.textPrimary) },
            text = { Text("Confirm this permanent action?", color = colors.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showA11yConfirmDialog = false
                    currentOnConfirmed()
                }) { Text("Confirm", color = colors.danger) }
            },
            dismissButton = {
                TextButton(onClick = { showA11yConfirmDialog = false }) { Text("Cancel") }
            },
        )
    }
}
