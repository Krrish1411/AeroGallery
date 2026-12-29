package io.github.krrish1411.aerogallery.ui.editor.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import io.github.krrish1411.aerogallery.ui.editor.engine.EditState

/**
 * Serializes `EditState` recipes as compact JSON (< 2 KB) for 1-tap Copy/Paste batch edits.
 */
object EditRecipeClipboard {

    private const val CLIP_LABEL = "aero_edit_recipe"

    fun copy(context: Context, state: EditState) {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cb.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, state.toJson()))
    }

    fun paste(context: Context): EditState? {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val text = cb.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: return null
        if (!text.trim().startsWith("{")) return null
        return EditState.fromJson(text)
    }
}
