package io.github.krrish1411.aerogallery.platform

/**
 * Prevents premature Vault auto-lock when opening the Android system file picker
 * while enforcing background lock timing on normal app pauses.
 */
object VaultLockGuard {

    @Volatile
    private var filePickerOpen: Boolean = false

    @Volatile
    private var pausedAtMs: Long = 0L

    fun markFilePickerOpened() {
        filePickerOpen = true
    }

    fun markFilePickerClosed() {
        filePickerOpen = false
    }

    fun isFilePickerOpen(): Boolean = filePickerOpen

    fun recordBackgroundPause() {
        if (!filePickerOpen) {
            pausedAtMs = System.currentTimeMillis()
        }
    }

    fun shouldAutoLockOnResume(graceMs: Long): Boolean {
        if (filePickerOpen) return false
        if (pausedAtMs == 0L) return false
        val elapsed = System.currentTimeMillis() - pausedAtMs
        pausedAtMs = 0L
        return elapsed >= graceMs
    }

    fun reset() {
        filePickerOpen = false
        pausedAtMs = 0L
    }
}
