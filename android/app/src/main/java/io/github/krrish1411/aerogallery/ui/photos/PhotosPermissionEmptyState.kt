package io.github.krrish1411.aerogallery.ui.photos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import io.github.krrish1411.aerogallery.ui.theme.Aero
import io.github.krrish1411.aerogallery.ui.theme.AeroTokens

private enum class MediaAccessState {
    FULL,
    PARTIAL,
    DENIED,
}

/**
 * Empty state for [PhotosScreen] supporting Android 14+ partial media access
 * (`READ_MEDIA_VISUAL_USER_SELECTED`), full access, and explicit denial rationale
 * without forcing an automatic redirect to system Settings.
 */
@Composable
internal fun PhotosEmptyState(
    onPermissionGranted: () -> Unit = {},
) {
    val colors = Aero.colors
    val context = LocalContext.current
    val activity = context as? Activity
    val requiredPerms = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.ACCESS_MEDIA_LOCATION,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    val fullPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    val hasFull = fullPerms.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    val hasPartial = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
    val accessState = when {
        hasFull -> MediaAccessState.FULL
        hasPartial -> MediaAccessState.PARTIAL
        else -> MediaAccessState.DENIED
    }

    var permanentlyDenied by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.any { it }) {
            permanentlyDenied = false
            onPermissionGranted()
        } else {
            val canShowRationale = activity != null && fullPerms.any {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }
            permanentlyDenied = !canShowRationale
        }
    }

    val title = when (accessState) {
        MediaAccessState.FULL -> "No media found"
        MediaAccessState.PARTIAL -> "Limited photo access active — no matching selected items"
        MediaAccessState.DENIED -> "Photo access needed"
    }
    val subtitle = when {
        accessState == MediaAccessState.FULL -> "Try clearing your filter or search."
        accessState == MediaAccessState.PARTIAL -> "Select more photos or grant full access so Aero Gallery can display them."
        permanentlyDenied -> "Permission was denied permanently. Open App Settings to allow photo and video access."
        else -> "Allow access so Aero Gallery can display your photos and videos."
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(32.dp),
    ) {
        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        if (accessState != MediaAccessState.FULL) {
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { permLauncher.launch(requiredPerms) },
                shape = RoundedCornerShape(AeroTokens.RadiusPill),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            ) {
                Text(if (accessState == MediaAccessState.PARTIAL) "Manage Selected Photos" else "Grant Photo & Video Access")
            }
            if (permanentlyDenied) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                },
                            )
                        }
                    },
                    shape = RoundedCornerShape(AeroTokens.RadiusPill),
                ) {
                    Text("Open App Settings")
                }
            }
        }
    }
}
