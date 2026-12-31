package io.github.krrish1411.aerogallery.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens

enum class AeroTab(
    val route: String,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
) {
    PHOTOS("photos", "Photos", Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    ALBUMS("albums", "Albums", Icons.Rounded.Collections, Icons.Outlined.Collections),
    TOOLS("tools", "Tools", Icons.Rounded.Build, Icons.Outlined.Build),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
}

/**
 * Native Material 3 expressive bottom navigation bar.
 * Filled icon when active, outlined when inactive, tonal 64x32 pill indicator,
 * subtle haptic tick, zero harsh divider line.
 */
@Composable
fun AeroBottomBar(
    currentRoute: String?,
    onNavigate: (AeroTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Aero.colors
    val haptics = LocalHapticFeedback.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (colors.isDark) colors.bgSurface else colors.bgSurfaceAlt)
            .navigationBarsPadding()
            .height(72.dp)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AeroTab.entries.forEach { tab ->
            val selected = currentRoute == tab.route
            val tint by animateColorAsState(
                targetValue = if (selected) colors.accent else colors.textSecondary,
                animationSpec = tween(AeroTokens.DurationMicro, easing = AeroTokens.EnterEasing),
                label = "tabTint",
            )
            val pillColor by animateColorAsState(
                targetValue = if (selected) colors.accent.copy(alpha = 0.14f) else Color.Transparent,
                animationSpec = tween(AeroTokens.DurationMicro, easing = AeroTokens.EnterEasing),
                label = "tabPill",
            )
            val pillWidth by animateDpAsState(
                targetValue = if (selected) 64.dp else 44.dp,
                animationSpec = tween(AeroTokens.DurationMicro, easing = AeroTokens.EnterEasing),
                label = "pillWidth",
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (!selected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onNavigate(tab)
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(pillWidth)
                        .height(32.dp)
                        .clip(RoundedCornerShape(AeroTokens.RadiusPill))
                        .background(pillColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (selected) tab.activeIcon else tab.inactiveIcon,
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = tint,
                    maxLines = 1,
                )
            }
        }
    }
}
