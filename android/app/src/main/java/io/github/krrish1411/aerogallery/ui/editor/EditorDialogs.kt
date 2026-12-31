package io.github.krrish1411.aerogallery.ui.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.krrish1411.aerogallery.ui.theme.Aero

@Composable
internal fun DiscardEditsDialog(
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        title = { Text("Discard unsaved edits?", color = colors.textPrimary) },
        text = { Text("Your current changes haven't been saved yet.", color = colors.textSecondary) },
        confirmButton = { TextButton(onClick = onDiscard) { Text("Discard", color = colors.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep Editing") } },
    )
}

@Composable
internal fun AddLabelDialog(
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Aero.colors
    var labelInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.bgSurface,
        title = { Text("Add Text Label", color = colors.textPrimary) },
        text = {
            OutlinedTextField(
                value = labelInput,
                onValueChange = { labelInput = it },
                label = { Text("Label text") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val txt = labelInput.trim()
                if (txt.isNotEmpty()) onAdd(txt)
                onDismiss()
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
