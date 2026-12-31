package io.github.krrish1411.aerogallery.ui.photos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.tnum

/**
 * Sleek 56dp collapsible Material 3 top bar for [PhotosScreen].
 * Keeps all touch targets at 48dp with zero bordered chip clutter.
 */
@Composable
fun PhotosTopBar(
    visible: Boolean,
    activeFolderName: String?,
    inSelection: Boolean,
    selectedCount: Int,
    searchOpen: Boolean,
    searchQuery: String,
    hasActiveFilter: Boolean,
    onClearSelection: () -> Unit,
    onClearFolder: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onOpenFilterSheet: () -> Unit,
) {
    val colors = Aero.colors

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = if (activeFolderName != null || inSelection) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (inSelection) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClearSelection, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = colors.textPrimary)
                        }
                        Text(
                            text = "$selectedCount selected",
                            style = MaterialTheme.typography.titleLarge.tnum(),
                            color = colors.textPrimary,
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        if (activeFolderName != null) {
                            IconButton(onClick = onClearFolder, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                            }
                        }
                        Text(
                            text = activeFolderName ?: "Photos",
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleSearch, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search", tint = colors.textPrimary)
                        }
                        Box {
                            IconButton(onClick = onOpenFilterSheet, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.Tune, contentDescription = "Filter & Layout", tint = colors.textPrimary)
                            }
                            if (hasActiveFilter) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent),
                                )
                            }
                        }
                    }
                }
            }

            if (searchOpen && !inSelection) {
                PhotosSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onClose = onCloseSearch,
                )
            }
        }
    }
}
