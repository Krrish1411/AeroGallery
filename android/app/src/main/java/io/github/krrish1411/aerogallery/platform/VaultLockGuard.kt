package io.github.krrish1411.aerogallery.platform

/**
 * Prevents premature Vault auto-lock when opening the Android system file picker
 * (capped to a 3-minute grace period) while enforcing background lock timing on pauses.
 */
object VaultLockGuard {

    private const val MAX_PICKER_GRACE_MS = 180_000L

    @Volatile
    private var filePickerOpen: Boolean = false

    @Volatile
    private var pickerOpenedAtMs: Long = 0L

    @Volatile
    private var pausedAtMs: Long = 0L

    fun markFilePickerOpened() {
        filePickerOpen = true
        pickerOpenedAtMs = System.currentTimeMillis()
    }

    fun markFilePickerClosed() {
        filePickerOpen = false
        pickerOpenedAtMs = 0L
    }

    fun isFilePickerOpen(): Boolean {
        if (!filePickerOpen) return false
        val elapsed = System.currentTimeMillis() - pickerOpenedAtMs
        return elapsed < MAX_PICKER_GRACE_MS
    }

    fun recordBackgroundPause() {
        if (!isFilePickerOpen()) {
            pausedAtMs = System.currentTimeMillis()
        }
    }

    fun shouldAutoLockOnResume(graceMs: Long): Boolean {
        if (isFilePickerOpen()) return false
        if (filePickerOpen) {
            // Picker grace expired
            markFilePickerClosed()
            return true
        }
        if (pausedAtMs == 0L) return false
        val elapsed = System.currentTimeMillis() - pausedAtMs
        pausedAtMs = 0L
        return elapsed >= graceMs
    }

    fun reset() {
        filePickerOpen = false
        pickerOpenedAtMs = 0L
        pausedAtMs = 0L
    }
}
