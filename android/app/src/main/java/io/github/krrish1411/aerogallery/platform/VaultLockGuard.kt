package io.github.krrish1411.aerogallery.platform

import android.os.SystemClock

/**
 * Prevents premature Vault auto-lock when opening the Android system file picker
 * (capped to a 3-minute grace period) while enforcing background lock timing on pauses
 * using a monotonic clock (`elapsedRealtime`) resistant to wall-clock rollback.
 */
object VaultLockGuard {

    private const val MAX_PICKER_GRACE_MS = 180_000L

    @Volatile
    private var filePickerOpen: Boolean = false

    @Volatile
    private var pickerOpenedAtMs: Long = 0L

    @Volatile
    private var pausedAtMs: Long = 0L

    private val activeIoLeases = java.util.concurrent.atomic.AtomicInteger(0)

    fun beginIoLease() { activeIoLeases.incrementAndGet() }

    fun endIoLease() { activeIoLeases.updateAndGet { (it - 1).coerceAtLeast(0) } }

    fun hasActiveIoLease(): Boolean = activeIoLeases.get() > 0

    fun markFilePickerOpened() {
        filePickerOpen = true
        pickerOpenedAtMs = SystemClock.elapsedRealtime()
    }

    fun markFilePickerClosed() {
        filePickerOpen = false
        pickerOpenedAtMs = 0L
    }

    fun isFilePickerOpen(): Boolean {
        if (!filePickerOpen) return false
        val elapsed = SystemClock.elapsedRealtime() - pickerOpenedAtMs
        return elapsed < MAX_PICKER_GRACE_MS
    }

    fun recordBackgroundPause() {
        if (!isFilePickerOpen()) {
            pausedAtMs = SystemClock.elapsedRealtime()
        }
    }

    fun shouldAutoLockOnResume(graceMs: Long): Boolean {
        if (isFilePickerOpen() || hasActiveIoLease()) return false
        if (filePickerOpen) {
            // Picker grace expired
            markFilePickerClosed()
            return true
        }
        if (pausedAtMs == 0L) return false
        val elapsed = SystemClock.elapsedRealtime() - pausedAtMs
        pausedAtMs = 0L
        return elapsed >= graceMs
    }

    fun reset() {
        filePickerOpen = false
        pickerOpenedAtMs = 0L
        pausedAtMs = 0L
    }
}
